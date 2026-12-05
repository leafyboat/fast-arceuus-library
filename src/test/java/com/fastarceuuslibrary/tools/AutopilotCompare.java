package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.solver.*;
import java.util.Locale;

/**
 * Models the Library Autopilot plugin's routing (docs/research/library-autopilot.md) with our evaluator.
 * Customers: 0 Villia, 1 Gracklebone, 2 Sam. Args: number of layouts, solver threads.
 */
public class AutopilotCompare
{
	static final int N = 15, FULL = (1 << N) - 1;

	/** Their next customer: alternate Villia/Gracklebone; after Sam, the nearer of the two. */
	static int next(TripTable t, int c)
	{
		if (c == 0) return 1;
		if (c == 1) return 0;
		return t.trip(c, 0, 0) <= t.trip(c, 1, 0) ? 0 : 1;
	}

	/** Greedily adds missing books whose extra cost on the from->to trip is at most maxDetour half-ticks. */
	static int greedy(TripTable t, int from, int to, int inventory, int p, int maxDetour)
	{
		int[] row = t.row(from, to);
		while (true)
		{
			int best = -1, bestDelta = Integer.MAX_VALUE;
			for (int m = FULL & ~inventory & ~p; m != 0; m &= m - 1)
			{
				int b = Integer.numberOfTrailingZeros(m);
				int d = row[p | 1 << b] - row[p];
				if (d < bestDelta) { bestDelta = d; best = b; }
			}
			if (best < 0 || bestDelta > maxDetour) return p;
			p |= 1 << best;
		}
	}

	static PolicyEvaluator.Strategy autopilot(TripTable t, int maxDetour)
	{
		return new PolicyEvaluator.Strategy()
		{
			public int forcedTrip(int c, int inv, int r) { return maxDetour < 0 ? 1 << r : greedy(t, c, c, inv, 1 << r, maxDetour); }
			public int restock(int c, int inv)
			{
				int e = next(t, c);
				return e << N | (maxDetour < 0 ? 0 : greedy(t, c, e, inv, 0, maxDetour));
			}
		};
	}

	public static void main(String[] a)
	{
		int layouts = Integer.parseInt(a[0]);
		int threads = Integer.parseInt(a[1]);
		int searchTicks = Timing.SEARCH, dialogue = Timing.DIALOGUE_PER_BOOK;
		// Efficient mode: 6 tiles of extra walking (running = 1 tile per half-tick) plus the search itself.
		int efficient = 6 + 2 * searchTicks;
		LibraryGraph g = LibraryGraph.create(MovementSettings.defaults());
		double[] sum = new double[4];
		for (int i = 0; i < layouts; i++)
		{
			Layout l = Layout.byId(i * LibraryData.LAYOUT_COUNT / layouts);
			RouteCosts rc = RouteCosts.build(g, l, searchTicks);
			TripTable t = new TripTable(rc);
			double opt = new PolicySolver(t, threads, 1e-3, () -> false).solve(rc).getGain();
			double naive = PolicyEvaluator.evaluate(t, autopilot(t, -1), 1e-3);
			double eff = PolicyEvaluator.evaluate(t, autopilot(t, efficient), 1e-3);
			double eff3 = PolicyEvaluator.evaluate(t, autopilot(t, 3 * 6 + 2 * searchTicks), 1e-3);
			double[] v = {opt, naive, eff, eff3};
			for (int k = 0; k < 4; k++) sum[k] += v[k];
			System.out.printf(Locale.ROOT, "layout %4d  optimal %.2f  autopilot %.2f  efficient %.2f  efficient(18 tiles) %.2f ticks/book%n",
				l.id(), opt / 2, naive / 2, eff / 2, eff3 / 2);
		}
		String[] names = {"Fast Arceuus Library (optimal)", "Library Autopilot, default", "Library Autopilot, efficient mode (6 tiles)", "Library Autopilot, efficient mode (18 tiles)"};
		for (int k = 0; k < 4; k++)
		{
			double ticks = sum[k] / layouts / 2;
			System.out.printf(Locale.ROOT, "%-46s %6.2f travel ticks/book  %4.0f books/h  %+5.1f%% time per book%n",
				names[k], ticks, 6000 / (ticks + dialogue), 100 * ((ticks + dialogue) / (sum[0] / layouts / 2 + dialogue) - 1));
		}
	}
}
