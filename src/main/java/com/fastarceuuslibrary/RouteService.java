package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.SearchGuide;
import com.fastarceuuslibrary.core.nav.DistanceField;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.nav.NavGraph;
import com.fastarceuuslibrary.core.plan.Plan;
import com.fastarceuuslibrary.core.plan.Planner;
import com.fastarceuuslibrary.core.plan.PlayerState;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;

/**
 * Background work: builds the navigation graph, solves the current layout, and turns player state
 * into plans. Nothing here runs on the client thread. Results are published as an immutable
 * {@link Snapshot} that overlays read without locking.
 */
@Slf4j
class RouteService
{
	enum Status
	{
		NO_LAYOUT,
		SOLVING,
		READY,
		FAILED
	}

	@Value
	static class Settings
	{
		MovementSettings movement;
		int searchTicks;
		int threads;
	}

	/** Everything the overlays need, published atomically. */
	@Value
	static class Snapshot
	{
		static final Snapshot EMPTY = new Snapshot(Status.NO_LAYOUT, null, null, null, Plan.none(),
			Collections.emptyList(), Collections.emptyList(), null, new int[0]);

		Status status;
		Layout layout;
		LibraryGraph graph;
		Solution solution;
		Plan plan;
		/** Node paths between consecutive stops of the current leg: entry i leads from stop i to stop i + 1. */
		List<int[]> legPaths;
		/** Node paths for the follow-up: from the last leg stop through each follow-up stop. */
		List<int[]> followUpPaths;
		/** State the plan was made for. */
		PlayerState state;
		/** Path from the player's tile (as of {@link #state}) to the first stop, so it can be drawn without waiting a tick. */
		int[] firstLeg;
	}

	private final ExecutorService solverExecutor = Executors.newSingleThreadExecutor(r -> daemon(r, "fal-solver"));
	private final ExecutorService planExecutor = Executors.newSingleThreadExecutor(r -> daemon(r, "fal-planner"));

	// Inputs (guarded by this)
	private Settings settings;
	private Layout layout;
	private PlayerState state;
	/** While the layout is unknown: remaining candidate layouts and the tracker's search results. */
	private BitSet candidates;
	private int[] searched;
	private boolean planQueued;

	// Derived (guarded by this)
	private LibraryGraph graph;
	private Settings graphSettings;
	private RouteCosts costs;
	private Layout costsLayout;
	private Settings costsSettings;
	private Solution solution;
	private Layout solutionLayout;
	private Settings solutionSettings;
	private Status status = Status.NO_LAYOUT;
	private AtomicBoolean solveCancel = new AtomicBoolean();

	private volatile Snapshot snapshot = Snapshot.EMPTY;

	private static Thread daemon(Runnable r, String name)
	{
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	}

	Snapshot getSnapshot()
	{
		return snapshot;
	}

	/**
	 * Called from the client thread whenever settings, layout or player state change.
	 *
	 * @param newCandidates while {@code newLayout} is null, the candidate layouts (a copy), else null
	 * @param newSearched   while {@code newLayout} is null, the tracker's search results, else null
	 */
	synchronized void update(Settings newSettings, Layout newLayout, PlayerState newState, BitSet newCandidates, int[] newSearched)
	{
		boolean settingsChanged = !Objects.equals(settings, newSettings);
		boolean layoutChanged = !Objects.equals(layout, newLayout);
		settings = newSettings;
		layout = newLayout;
		state = newState;
		candidates = newCandidates;
		searched = newSearched;

		if (settingsChanged || layoutChanged)
		{
			solveCancel.set(true);
			solution = null;
			solutionLayout = null;
			status = layout == null ? Status.NO_LAYOUT : Status.SOLVING;
			if (layout != null)
			{
				startSolve(layout, settings);
			}
		}
		schedulePlan();
	}

	private void startSolve(Layout forLayout, Settings forSettings)
	{
		AtomicBoolean cancel = new AtomicBoolean();
		solveCancel = cancel;
		solverExecutor.submit(() ->
		{
			try
			{
				RouteCosts rc = costsFor(forLayout, forSettings);
				if (rc == null || cancel.get())
				{
					return;
				}
				TripTable trips = new TripTable(rc);
				Solution s = new PolicySolver(trips, forSettings.getThreads(), 1e-3, cancel::get).solve(rc);
				if (s == null || cancel.get())
				{
					return;
				}
				log.debug("Solved layout {} in {} ms: {} half-ticks per book", forLayout.id(), s.getSolveMillis(), s.getGain());
				synchronized (this)
				{
					if (forLayout.equals(layout) && forSettings.equals(settings))
					{
						solution = s;
						solutionLayout = forLayout;
						solutionSettings = forSettings;
						status = Status.READY;
					}
				}
				schedulePlan();
			}
			catch (RuntimeException e)
			{
				log.warn("Arceuus library solve failed", e);
				synchronized (this)
				{
					if (forLayout.equals(layout))
					{
						status = Status.FAILED;
					}
				}
				schedulePlan();
			}
		});
	}

	private synchronized void schedulePlan()
	{
		if (planQueued)
		{
			return;
		}
		planQueued = true;
		planExecutor.submit(this::runPlan);
	}

	private void runPlan()
	{
		Settings s;
		Layout l;
		PlayerState st;
		Solution sol;
		Status stat;
		BitSet cand;
		int[] done;
		synchronized (this)
		{
			planQueued = false;
			s = settings;
			l = layout;
			st = state;
			cand = candidates;
			done = searched;
			stat = status;
			sol = (solution != null && Objects.equals(solutionLayout, l) && Objects.equals(solutionSettings, s)) ? solution : null;
		}
		try
		{
			if (s == null || l == null || st == null)
			{
				LibraryGraph g = s == null ? null : graphFor(s);
				Plan plan = Plan.none();
				int[] firstLeg = new int[0];
				if (g != null && l == null && st != null && st.getPlayerNode() >= 0 && cand != null && done != null)
				{
					// Layout unknown: point at the bookcase whose search tells us the most per tick.
					int search = 2 * s.getSearchTicks();
					SearchGuide.Pick pick = SearchGuide.next(cand, done, SearchGuide.travelFrom(g, st.getPlayerNode()), search);
					if (pick != null)
					{
						Plan.Stop stop = Plan.Stop.explore(pick.getSlot(), g.slotTiles(pick.getSlot()));
						plan = Plan.explore(stop, pick.getTravel() + search);
						firstLeg = walkedPath(g, fieldFor(g, stop), st.getPlayerNode(), stop);
					}
				}
				snapshot = new Snapshot(stat, l, g, null, plan, Collections.emptyList(), Collections.emptyList(), st, firstLeg);
				return;
			}
			LibraryGraph g = graphFor(s);
			RouteCosts rc = costsFor(l, s);
			Plan plan = new Planner(g, l, rc, sol).plan(st);
			List<int[]> leg = new ArrayList<>();
			for (int i = 0; i + 1 < plan.getStops().size(); i++)
			{
				leg.add(path(g, plan.getStops().get(i), plan.getStops().get(i + 1)));
			}
			List<int[]> follow = new ArrayList<>();
			Plan.Stop prev = plan.getStops().isEmpty() ? null : plan.getStops().get(plan.getStops().size() - 1);
			for (Plan.Stop next : plan.getFollowUp())
			{
				if (prev != null)
				{
					follow.add(path(g, prev, next));
				}
				prev = next;
			}
			int[] firstLeg = new int[0];
			if (!plan.getStops().isEmpty() && st.getPlayerNode() >= 0)
			{
				Plan.Stop first = plan.getStops().get(0);
				firstLeg = walkedPath(g, fieldFor(g, first), st.getPlayerNode(), first);
			}
			snapshot = new Snapshot(stat, l, g, sol, plan, leg, follow, st, firstLeg);
		}
		catch (RuntimeException e)
		{
			log.warn("Arceuus library planning failed", e);
		}
	}

	/** Shortest node path from the stop {@code from} (its best tile) to {@code to}. */
	private static int[] path(LibraryGraph g, Plan.Stop from, Plan.Stop to)
	{
		DistanceField field = fieldFor(g, to);
		int start = field.closest(from.getTargetNodes());
		return walkedPath(g, field, start, to);
	}

	/** Route from {@code start} to {@code stop}, drawn the way the game walks it. */
	static int[] walkedPath(LibraryGraph g, DistanceField field, int start, Plan.Stop stop)
	{
		return g.getNav().asWalked(trace(field, start), stop.getTargetNodes());
	}

	static DistanceField fieldFor(LibraryGraph g, Plan.Stop stop)
	{
		if (stop.isBookcase())
		{
			return g.fieldToSlot(stop.getSlot());
		}
		return g.fieldToCustomer(stop.getCustomer().ordinal());
	}

	/** Follow next-pointers from {@code start} until a target is reached. */
	static int[] trace(DistanceField field, int start)
	{
		if (start < 0 || field.distance(start) >= NavGraph.INF)
		{
			return new int[0];
		}
		int[] buf = new int[64];
		int n = 0;
		int cur = start;
		while (cur >= 0 && n < 4096)
		{
			if (n == buf.length)
			{
				int[] bigger = new int[buf.length * 2];
				System.arraycopy(buf, 0, bigger, 0, n);
				buf = bigger;
			}
			buf[n++] = cur;
			cur = field.next(cur);
		}
		int[] out = new int[n];
		System.arraycopy(buf, 0, out, 0, n);
		return out;
	}

	private synchronized LibraryGraph graphFor(Settings s)
	{
		if (graph == null || !Objects.equals(graphSettings.getMovement(), s.getMovement()))
		{
			graph = LibraryGraph.create(s.getMovement());
			graphSettings = s;
			costs = null;
		}
		return graph;
	}

	private RouteCosts costsFor(Layout l, Settings s)
	{
		LibraryGraph g = graphFor(s);
		synchronized (this)
		{
			if (costs != null && l.equals(costsLayout) && s.equals(costsSettings))
			{
				return costs;
			}
		}
		RouteCosts rc = RouteCosts.build(g, l, s.getSearchTicks());
		synchronized (this)
		{
			costs = rc;
			costsLayout = l;
			costsSettings = s;
		}
		return rc;
	}

	void shutdown()
	{
		solveCancel.set(true);
		solverExecutor.shutdownNow();
		planExecutor.shutdownNow();
	}
}
