package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;

public class SolveBenchmark
{
	public static void main(String[] args)
	{
		int threads = args.length > 0 ? Integer.parseInt(args[0]) : 1;
		LibraryGraph g = LibraryGraph.create(MovementSettings.defaults());
		for (int id : new int[]{0, 777, 1500})
		{
			Layout layout = Layout.byId(id);
			long t0 = System.nanoTime();
			RouteCosts rc = RouteCosts.build(g, layout, Timing.SEARCH);
			long t1 = System.nanoTime();
			TripTable tt = new TripTable(rc);
			long t2 = System.nanoTime();
			Solution s = new PolicySolver(tt, threads, 1e-3, () -> false).solve(rc);
			long t3 = System.nanoTime();
			System.out.printf("layout %d: costs %.0f ms, trips %.0f ms, solve %.0f ms (%d improve, %d eval); gain %.4f [%.4f, %.4f] half-ticks; %.1f ticks/book; %.0f books/h (tick-perfect)%n",
				id, (t1 - t0) / 1e6, (t2 - t1) / 1e6, (t3 - t2) / 1e6, s.getImprovementSweeps(), s.getEvaluationSweeps(),
				s.getGain(), s.getGainLowerBound(), s.getGainUpperBound(), s.ticksPerBook(0), s.booksPerHour(Timing.DIALOGUE_PER_BOOK));
		}
	}
}
