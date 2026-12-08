package com.fastarceuuslibrary.core.plan;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.solver.PolicyEvaluator;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;
import java.util.List;
import java.util.Random;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import org.junit.BeforeClass;
import org.junit.Test;

public class PlannerTest
{
	private static final int N = RouteCosts.BOOKS;
	private static final int FULL = (1 << N) - 1;

	private static LibraryGraph graph;
	private static Layout layout;
	private static RouteCosts costs;
	private static TripTable trips;
	private static Solution solution;

	@BeforeClass
	public static void setUp()
	{
		graph = LibraryGraph.create(MovementSettings.defaults());
		layout = Layout.byId(321);
		costs = RouteCosts.build(graph, layout, 2);
		trips = new TripTable(costs);
		solution = new PolicySolver(trips, 1e-4, () -> false).solve();
	}

	private static int searchedMask(List<Plan.Stop> stops)
	{
		int mask = 0;
		for (Plan.Stop s : stops)
		{
			if (s.getType() == Plan.StopType.SEARCH)
			{
				mask |= s.getBook().bit();
			}
		}
		return mask;
	}

	@Test
	public void fetchFromCustomerMatchesSolvedPolicyValue()
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		Random rng = new Random(5);
		for (int i = 0; i < 200; i++)
		{
			int c = rng.nextInt(3);
			int r = rng.nextInt(N);
			int s = rng.nextInt(1 << N) & ~(1 << r);
			// Unknown position: planner assumes the player is standing at the requesting customer.
			Plan plan = planner.plan(new PlayerState(-1, s, c, r, -1, 0));
			assertEquals(Plan.Reason.FETCH, plan.getReason());
			int p = searchedMask(plan.getStops());
			assertTrue((p & (1 << r)) != 0);
			double planned = trips.trip(c, c, p) + solution.restockValue(c, (s | p) & ~(1 << r));
			int best = PolicyEvaluator.forcedTrip(solution, trips, c, s, r);
			double optimal = trips.trip(c, c, best) + solution.restockValue(c, (s | best) & ~(1 << r));
			assertEquals(optimal, planned, 1e-6);
			Plan.Stop last = plan.getStops().get(plan.getStops().size() - 1);
			assertEquals(Plan.StopType.DELIVER, last.getType());
			assertEquals(Customer.byIndex(c), last.getCustomer());
		}
	}

	@Test
	public void heldRequestIsDeliveredImmediately()
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		int s = Book.RADAS_CENSUS.bit() | Book.TWILL_ACCORD.bit();
		Plan plan = planner.plan(new PlayerState(-1, s, Customer.SAM.ordinal(), Book.TWILL_ACCORD.ordinal(), -1, 0));
		assertEquals(Plan.Reason.DELIVER_HELD, plan.getReason());
		assertEquals(1, plan.getStops().size());
		assertEquals(Plan.StopType.DELIVER, plan.getStops().get(0).getType());
		// Follow-up never returns to the customer just helped.
		Plan.Stop ask = plan.getFollowUp().get(plan.getFollowUp().size() - 1);
		assertEquals(Plan.StopType.ASK, ask.getType());
		assertNotEquals(Customer.SAM, ask.getCustomer());
	}

	@Test
	public void searchesKeepTheRestOfTheTrip()
	{
		// After each search the re-plan must keep the rest of the trip, including once the requested book is held.
		Planner planner = new Planner(graph, layout, costs, solution);
		Random rng = new Random(7);
		int heldMidTrip = 0;
		for (int i = 0; i < 300; i++)
		{
			int c = rng.nextInt(3);
			int r = rng.nextInt(N);
			int s = rng.nextInt(1 << N) & ~(1 << r);
			List<Plan.Stop> rest = planner.plan(new PlayerState(-1, s, c, r, -1, 0)).getStops();
			while (rest.get(0).getType() == Plan.StopType.SEARCH)
			{
				s |= rest.get(0).getBook().bit();
				heldMidTrip += (s & (1 << r)) != 0 && rest.size() > 2 ? 1 : 0;
				Plan next = planner.plan(new PlayerState(rest.get(0).getTargetNodes()[0], s, c, r, -1, 0));
				assertEquals(rest.subList(1, rest.size()), next.getStops());
				rest = next.getStops();
			}
		}
		assertTrue(heldMidTrip > 0);
	}

	@Test
	public void routeAndFollowUpHoldUntilTheHandIn()
	{
		// Walking the route as drawn changes neither the stops nor the follow-up, and the plan after the
		// hand-in is the follow-up, with customers on their spawn point or seen elsewhere.
		Planner planner = new Planner(graph, layout, costs, solution);
		Random rng = new Random(11);
		for (int i = 0; i < 200; i++)
		{
			int c = rng.nextInt(3);
			int r = rng.nextInt(N);
			int s = rng.nextInt(1 << N) & ~(1 << r);
			int[] nodes = i % 2 == 0 ? null : seen(rng);
			int node = graph.customerTiles((c + 1) % 3)[0];
			Plan plan = planner.plan(new PlayerState(node, s, c, r, -1, 0, nodes, false));
			while (true)
			{
				Plan.Stop stop = plan.getStops().get(0);
				int[] path = Planner.walk(graph, node, plan.getStops().subList(0, 1), nodes).get(0);
				node = path[path.length - 1];
				if (stop.getType() == Plan.StopType.DELIVER)
				{
					break;
				}
				s |= stop.getBook().bit();
				Plan next = planner.plan(new PlayerState(node, s, c, r, -1, 0, nodes, false));
				assertEquals(plan.getStops().subList(1, plan.getStops().size()), next.getStops());
				assertEquals(plan.getFollowUp(), next.getFollowUp());
				plan = next;
			}
			Plan after = planner.plan(new PlayerState(node, s & ~(1 << r), -1, -1, c, 0, nodes, false));
			assertEquals(plan.getFollowUp(), after.getStops());
		}
	}

	@Test
	public void heldRequestIsHandedOverWhereYouStand()
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		Random rng = new Random(13);
		for (int i = 0; i < 100; i++)
		{
			int c = rng.nextInt(3);
			int r = rng.nextInt(N);
			int s = rng.nextInt(1 << N) | 1 << r;
			int[] nodes = seen(rng);
			int node = graph.tilesAround(nodes[c])[0];
			Plan plan = planner.plan(new PlayerState(node, s, c, r, -1, 0, nodes, true));
			assertEquals(1, plan.getStops().size());
			Plan after = planner.plan(new PlayerState(node, s & ~(1 << r), -1, -1, c, 0, nodes, false));
			assertEquals(plan.getFollowUp(), after.getStops());
		}
	}

	/** A tile each customer might be seen on, within two of their spawn point. */
	private static int[] seen(Random rng)
	{
		int[] nodes = new int[Customer.COUNT];
		for (int c = 0; c < nodes.length; c++)
		{
			Customer customer = Customer.byIndex(c);
			int x;
			int y;
			do
			{
				x = customer.getSpawnX() + rng.nextInt(5) - 2;
				y = customer.getSpawnY() + rng.nextInt(5) - 2;
			}
			while (!graph.getNav().getGrid().isWalkable(x, y, 0));
			nodes[c] = graph.getNav().node(x, y, 0);
		}
		return nodes;
	}

	@Test
	public void nextCustomerSkipsLastHelped()
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		for (int last = 0; last < 3; last++)
		{
			Plan plan = planner.plan(new PlayerState(-1, FULL, -1, -1, last, 0));
			Plan.Stop ask = plan.getStops().get(plan.getStops().size() - 1);
			assertEquals(Plan.StopType.ASK, ask.getType());
			assertNotEquals(Customer.byIndex(last), ask.getCustomer());
		}
	}

	@Test
	public void plansFromAnArbitraryTile()
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		// Standing next to some top-floor bookcase holding nothing, with a request outstanding.
		int node = graph.slotTiles(300)[0];
		Plan plan = planner.plan(new PlayerState(node, 0, Customer.VILLIA.ordinal(), Book.SOUL_JOURNEY.ordinal(), 1, 0));
		assertEquals(Plan.Reason.FETCH, plan.getReason());
		assertTrue((searchedMask(plan.getStops()) & Book.SOUL_JOURNEY.bit()) != 0);
		assertTrue(plan.getLegHalfTicks() > 0);
	}

	@Test
	public void unknownRequestGivesNoRoute()
	{
		Planner planner = new Planner(graph, layout, costs, solution);
		int villiaOrSam = (1 << Customer.VILLIA.ordinal()) | (1 << Customer.SAM.ordinal());
		Plan plan = planner.plan(new PlayerState(-1, 0, -1, -1, -1, villiaOrSam));
		assertEquals(Plan.Reason.UNKNOWN_REQUEST, plan.getReason());
		assertTrue(plan.getStops().isEmpty());
		assertTrue(plan.getFollowUp().isEmpty());
	}

	@Test
	public void heuristicFallbackCollectsEverythingMissing()
	{
		Planner planner = new Planner(graph, layout, costs, null);
		int s = Book.RADAS_CENSUS.bit();
		Plan plan = planner.plan(new PlayerState(-1, s, 0, Book.SOUL_JOURNEY.ordinal(), -1, 0));
		assertEquals(FULL & ~s, searchedMask(plan.getStops()));
		assertTrue(!plan.isOptimal());
	}
}
