package com.fastarceuuslibrary.core;

import static org.junit.Assert.assertEquals;

import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.plan.Plan;
import com.fastarceuuslibrary.core.plan.Planner;
import com.fastarceuuslibrary.core.plan.PlayerState;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.Test;

/**
 * Pins what the plugin decides: the solved policy, the plan and walked paths for a fixed set of player
 * states (with and without a solution), and a guided layout search. Each part is a digest, so any
 * change to a route fails here. When a change is meant to alter routes, update the expected line and
 * say why in the pull request.
 */
public class BehaviourTest
{
	private static final int STATES = 300;

	@Test
	public void runningWithBothRailings()
	{
		assertBehaviour(777, 62, true,
			"gain 59.599459 policy 49f0674c3659276d plans 1fb9bd8984623920 search 31b9b5498ab93341 heuristic 59dc3656009604cf");
	}

	@Test
	public void runningWithTheLowRailingOnly()
	{
		assertBehaviour(0, 52, true,
			"gain 56.201397 policy e3eefb4d8384d1be plans e31b765588b31455 search 64e3472a6fbba3d4 heuristic a5131e1de6fa4a67");
	}

	@Test
	public void walkingWithoutRailings()
	{
		assertBehaviour(1500, 0, false,
			"gain 109.516639 policy b6df828a0e825009 plans 4be4038b492b7ba9 search eb4644716cbfe3cf heuristic 098f04f777bf3d06");
	}

	private static void assertBehaviour(int layoutId, int agility, boolean running, String expected)
	{
		LibraryGraph graph = LibraryGraph.create(new MovementSettings(running, Timing.STAIRS, Timing.RAILING, agility));
		Layout layout = Layout.byId(layoutId);
		RouteCosts costs = RouteCosts.build(graph, layout, Timing.SEARCH);
		Solution solution = new PolicySolver(new TripTable(costs), 1e-3, () -> false).solve();
		// The search in between visits other bookcases, so the second set of plans also runs after
		// distance fields have been evicted from the cache and rebuilt.
		String actual = String.format(Locale.ROOT, "gain %.6f policy %s plans %s search %s heuristic %s",
			solution.getGain(),
			policy(solution),
			plans(graph, layout, costs, solution),
			search(graph, layout),
			plans(graph, layout, costs, null));
		assertEquals(expected, actual);
	}

	private static String policy(Solution solution)
	{
		StringBuilder sb = new StringBuilder();
		for (int c = 0; c < Customer.COUNT; c++)
		{
			for (int s = 0; s <= Book.ALL_REQUESTABLE; s++)
			{
				sb.append(solution.restockCustomer(c, s)).append(':').append(solution.restockBooks(c, s)).append(' ');
			}
		}
		return digest(sb);
	}

	/** Plans and walked paths for the same seeded player states every run. */
	private static String plans(LibraryGraph graph, Layout layout, RouteCosts costs, Solution solution)
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		Random rnd = new Random(1);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < STATES; i++)
		{
			PlayerState state = randomState(rnd, graph);
			Plan plan = planner.plan(state);
			sb.append(plan.getReason()).append(' ').append(plan.getLegHalfTicks()).append(' ').append(plan.isOptimal());
			plan.getStops().forEach(s -> append(sb.append(" > "), s));
			sb.append(" then");
			plan.getFollowUp().forEach(s -> append(sb.append(" > "), s));
			List<Plan.Stop> stops = new ArrayList<>(plan.getStops());
			stops.addAll(plan.getFollowUp());
			for (int[] path : Planner.walk(graph, state.getPlayerNode(), stops, state.getCustomerNodes()))
			{
				sb.append(' ').append(Arrays.toString(path));
			}
			sb.append('\n');
		}
		return digest(sb);
	}

	private static void append(StringBuilder sb, Plan.Stop stop)
	{
		sb.append(stop.getType())
			.append(' ').append(stop.getBook() == null ? -1 : stop.getBook().ordinal())
			.append(' ').append(stop.getSlot())
			.append(' ').append(stop.getCustomer() == null ? -1 : stop.getCustomer().ordinal());
	}

	/** Searches where the search guide says until the layout is known, starting next to Gracklebone. */
	private static String search(LibraryGraph graph, Layout layout)
	{
		LayoutTracker tracker = new LayoutTracker();
		int node = graph.customerTiles(Customer.GRACKLEBONE.ordinal())[0];
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 100 && tracker.solved() == null; i++)
		{
			SearchGuide.Pick pick = SearchGuide.next(tracker.candidates(), tracker.searchedBookcases(),
				SearchGuide.travelFrom(graph, node), 2 * Timing.SEARCH);
			if (pick == null)
			{
				break;
			}
			int slot = pick.getSlot();
			int[] path = Planner.walk(graph, node, Collections.singletonList(Plan.Stop.explore(slot, graph.slotTiles(slot))), null).get(0);
			node = path[path.length - 1];
			int found = layout.booksAt(slot) & Book.ALL_REQUESTABLE;
			tracker.observe(slot, found == 0 ? null : Book.byOrdinal(Integer.numberOfTrailingZeros(found)));
			sb.append(slot).append(' ').append(pick.getTravel()).append(' ').append(Arrays.toString(path)).append('\n');
		}
		sb.append(tracker.solved() == null ? -1 : tracker.solved().id());
		return digest(sb);
	}

	/**
	 * A player somewhere in the library (or outside it), holding a typical set of books (the policy
	 * holds about 11), in each request situation, with customers on or next to their spawn tile.
	 */
	private static PlayerState randomState(Random rnd, LibraryGraph graph)
	{
		int node;
		if (rnd.nextInt(20) == 0)
		{
			node = -1;
		}
		else
		{
			int[] tiles = rnd.nextInt(4) == 0 ? graph.customerTiles(rnd.nextInt(Customer.COUNT))
				: graph.slotTiles(rnd.nextInt(LibraryData.SLOT_COUNT));
			node = tiles[rnd.nextInt(tiles.length)];
		}
		int inventory = rnd.nextInt(1 << Book.REQUESTABLE_COUNT) | rnd.nextInt(1 << Book.REQUESTABLE_COUNT);
		int[] customers = null;
		if (rnd.nextBoolean())
		{
			customers = new int[Customer.COUNT];
			for (int c = 0; c < Customer.COUNT; c++)
			{
				Customer customer = Customer.byIndex(c);
				int spawn = graph.getNav().node(customer.getSpawnX(), customer.getSpawnY(), 0);
				int[] around = graph.tilesAround(spawn);
				customers[c] = rnd.nextBoolean() ? spawn : around[rnd.nextInt(around.length)];
			}
		}
		int c = rnd.nextInt(Customer.COUNT);
		switch (rnd.nextInt(4))
		{
			case 0:
				return new PlayerState(node, inventory, -1, -1, c, 0, customers, false);
			case 1:
				// Some customer may hold a request we haven't seen.
				return new PlayerState(node, inventory, -1, -1, c, 1 << rnd.nextInt(Customer.COUNT), customers, false);
			default:
				int book = rnd.nextInt(Book.REQUESTABLE_COUNT);
				boolean handIn = (inventory & (1 << book)) != 0 && rnd.nextInt(4) == 0;
				return new PlayerState(node, inventory, c, book, (c + 1) % Customer.COUNT, 0, customers, handIn);
		}
	}

	/** First 16 hex digits of the SHA-256 of the text. */
	private static String digest(CharSequence text)
	{
		try
		{
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
			StringBuilder hex = new StringBuilder();
			for (int i = 0; i < 8; i++)
			{
				hex.append(String.format("%02x", hash[i]));
			}
			return hex.toString();
		}
		catch (NoSuchAlgorithmException e)
		{
			throw new AssertionError(e);
		}
	}
}
