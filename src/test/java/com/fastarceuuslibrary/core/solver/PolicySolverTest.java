package com.fastarceuuslibrary.core.solver;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.BeforeClass;
import org.junit.Test;

public class PolicySolverTest
{
	private static final int N = RouteCosts.BOOKS;
	private static final int C = RouteCosts.CUSTOMERS;

	private static RouteCosts costs;
	private static TripTable trips;
	private static Solution solution;

	@BeforeClass
	public static void solveOneLayout()
	{
		LibraryGraph graph = LibraryGraph.create(MovementSettings.defaults());
		costs = RouteCosts.build(graph, Layout.byId(900), 2);
		trips = new TripTable(costs);
		solution = new PolicySolver(trips, 4, 1e-4, () -> false).solve(costs);
	}

	@Test
	public void boundsAreTight()
	{
		assertTrue(solution.getGainUpperBound() - solution.getGainLowerBound() < 1e-3);
		assertTrue(solution.getGain() > 0);
	}

	@Test
	public void withoutTravelEveryBookCostsOneSearch()
	{
		int[][] b2b = new int[N][N];
		int[][] c2b = new int[C][N];
		int[][] b2c = new int[N][C];
		int[][] c2c = new int[C][C];
		RouteCosts free = RouteCosts.of(b2b, c2b, b2c, c2c, 4);
		Solution s = new PolicySolver(new TripTable(free), 4, 1e-6, () -> false).solve(free);
		// Each delivered book must be searched for exactly once in the long run.
		assertEquals(4.0, s.getGain(), 1e-3);
	}

	@Test
	public void optimalBeatsEveryBaseline()
	{
		double opt = solution.getGain();
		double[] baselines = {
			PolicyEvaluator.evaluate(trips, PolicyEvaluator.naive(trips), 1e-4),
			PolicyEvaluator.evaluate(trips, PolicyEvaluator.collectAll(trips), 1e-4),
			PolicyEvaluator.evaluate(trips, PolicyEvaluator.grabNearby(trips, 14), 1e-4),
			new PolicySolver(trips, 4, 1e-4, () -> false, false).solve(costs).getGain(),
		};
		for (double b : baselines)
		{
			assertTrue("optimal " + opt + " vs baseline " + b, opt <= b + 1e-3);
		}
	}

	@Test
	public void evaluatingTheOptimalPolicyReproducesItsGain()
	{
		double eval = PolicyEvaluator.evaluate(trips, PolicyEvaluator.optimal(solution), 1e-4);
		assertEquals(solution.getGain(), eval, 1e-2);
	}

	@Test
	public void simulationAgreesWithExactValue()
	{
		Simulator.Stats st = Simulator.run(trips, PolicyEvaluator.optimal(solution), 300_000, 1000, 3);
		double rel = Math.abs(st.halfTicksPerBook() - solution.getGain()) / solution.getGain();
		assertTrue("simulated " + st.halfTicksPerBook() + " vs exact " + solution.getGain(), rel < 0.01);
	}

	@Test
	public void forcedTripAlwaysIncludesRequestAndOnlyMissingBooks()
	{
		java.util.Random rng = new java.util.Random(9);
		for (int i = 0; i < 2000; i++)
		{
			int c = rng.nextInt(C);
			int s = rng.nextInt(1 << N);
			int r = rng.nextInt(N);
			s &= ~(1 << r);
			int p = solution.forcedTrip(c, s, r);
			assertTrue((p & (1 << r)) != 0);
			assertEquals(0, p & s);
			assertTrue(solution.restockCustomer(c, s) != c);
			assertEquals(0, solution.restockBooks(c, s) & s);
		}
	}
}
