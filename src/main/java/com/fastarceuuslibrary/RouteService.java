package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.SearchGuide;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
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

	/** Everything the overlays need, published atomically. */
	@Value
	static class Snapshot
	{
		static final Snapshot EMPTY = new Snapshot(Status.NO_LAYOUT, null, null, null, Plan.none(),
			Collections.emptyList(), Collections.emptyList(), null, new int[0], null);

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
		/** Where each customer was seen when the paths were drawn (see {@link Planner#walk}). */
		int[] customerNodes;
	}

	private final ExecutorService solverExecutor = Executors.newSingleThreadExecutor(r -> daemon(r, "fal-solver"));
	private final ExecutorService planExecutor = Executors.newSingleThreadExecutor(r -> daemon(r, "fal-planner"));

	// Inputs (guarded by this)
	private MovementSettings settings;
	private Layout layout;
	private PlayerState state;
	/** While the layout is unknown: remaining candidate layouts and the tracker's search results. */
	private BitSet candidates;
	private int[] searched;
	private boolean planQueued;
	/** Where each customer stands now, for drawing; plans use the positions in {@link #state}. */
	private int[] customerNodes;
	private boolean redrawQueued;

	// Derived (guarded by this)
	private LibraryGraph graph;
	private MovementSettings graphSettings;
	private RouteCosts costs;
	private Layout costsLayout;
	private MovementSettings costsSettings;
	private Solution solution;
	private Layout solutionLayout;
	private MovementSettings solutionSettings;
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
	synchronized void update(MovementSettings newSettings, Layout newLayout, PlayerState newState, BitSet newCandidates, int[] newSearched)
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

	private void startSolve(Layout forLayout, MovementSettings forSettings)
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
				Solution s = new PolicySolver(trips, 1e-3, cancel::get).solve();
				if (s == null || cancel.get())
				{
					return;
				}
				log.debug("Solved layout {}: {} half-ticks per book", forLayout.id(), s.getGain());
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

	/** Called from the client thread when a customer moves: redraws the paths, keeping the plan. */
	synchronized void setCustomerNodes(int[] nodes)
	{
		customerNodes = nodes;
		if (!redrawQueued)
		{
			redrawQueued = true;
			planExecutor.submit(this::redraw);
		}
	}

	private void redraw()
	{
		int[] nodes;
		synchronized (this)
		{
			redrawQueued = false;
			nodes = customerNodes;
		}
		Snapshot s = snapshot;
		if (s.getGraph() != null && s.getState() != null)
		{
			snapshot = drawn(s.getStatus(), s.getLayout(), s.getGraph(), s.getSolution(), s.getPlan(), s.getState(), nodes);
		}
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
		MovementSettings s;
		Layout l;
		PlayerState st;
		Solution sol;
		Status stat;
		BitSet cand;
		int[] done;
		int[] nodes;
		synchronized (this)
		{
			planQueued = false;
			nodes = customerNodes;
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
				if (g != null && l == null && st != null && st.getPlayerNode() >= 0 && cand != null && done != null)
				{
					// Layout unknown: point at the bookcase whose search tells us the most per tick.
					int search = 2 * Timing.SEARCH;
					SearchGuide.Pick pick = SearchGuide.next(cand, done, SearchGuide.travelFrom(g, st.getPlayerNode()), search);
					if (pick != null)
					{
						Plan.Stop stop = Plan.Stop.explore(pick.getSlot(), g.slotTiles(pick.getSlot()));
						plan = Plan.explore(stop, pick.getTravel() + search);
					}
				}
				snapshot = g == null || st == null
					? new Snapshot(stat, l, g, null, plan, Collections.emptyList(), Collections.emptyList(), st, new int[0], nodes)
					: drawn(stat, l, g, null, plan, st, nodes);
				return;
			}
			LibraryGraph g = graphFor(s);
			RouteCosts rc = costsFor(l, s);
			snapshot = drawn(stat, l, g, sol, new Planner(g, l, rc, sol).plan(st), st, nodes);
		}
		catch (RuntimeException e)
		{
			log.warn("Arceuus library planning failed", e);
		}
	}

	/** The plan with its paths: one walk from the player through the stops and on through the follow-up. */
	private static Snapshot drawn(Status stat, Layout l, LibraryGraph g, Solution sol, Plan plan, PlayerState st, int[] nodes)
	{
		List<Plan.Stop> stops = new ArrayList<>(plan.getStops());
		int n = stops.size();
		stops.addAll(plan.getFollowUp());
		List<int[]> paths = Planner.walk(g, st.getPlayerNode(), stops, nodes);
		List<int[]> legs = n < 2 ? Collections.emptyList() : paths.subList(1, n);
		List<int[]> follow = n == 0 ? Collections.emptyList() : paths.subList(n, paths.size());
		return new Snapshot(stat, l, g, sol, plan, legs, follow, st, n == 0 ? new int[0] : paths.get(0), nodes);
	}

	private synchronized LibraryGraph graphFor(MovementSettings s)
	{
		if (graph == null || !graphSettings.equals(s))
		{
			graph = LibraryGraph.create(s);
			graphSettings = s;
			costs = null;
		}
		return graph;
	}

	private RouteCosts costsFor(Layout l, MovementSettings s)
	{
		LibraryGraph g = graphFor(s);
		synchronized (this)
		{
			if (costs != null && l.equals(costsLayout) && s.equals(costsSettings))
			{
				return costs;
			}
		}
		RouteCosts rc = RouteCosts.build(g, l, Timing.SEARCH);
		synchronized (this)
		{
			costs = rc;
			costsLayout = l;
			costsSettings = s;
		}
		return rc;
	}

	synchronized void shutdown()
	{
		solveCancel.set(true);
		solverExecutor.shutdownNow();
		planExecutor.shutdownNow();
	}
}
