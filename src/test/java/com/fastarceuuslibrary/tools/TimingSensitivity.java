package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;
import java.util.Locale;

/**
 * How much the books/hour ceiling depends on each timing assumption: solves a sample of layouts
 * under several settings and prints the mean travel ticks per book and books/hour.
 * <p>
 * Args: layouts to sample (default 12), solver threads (default 8), then any number of
 * "search,stairs,railing,agility" settings (default: a built-in list).
 */
public class TimingSensitivity
{
	public static void main(String[] args)
	{
		int n = args.length > 0 ? Integer.parseInt(args[0]) : 12;
		int threads = args.length > 1 ? Integer.parseInt(args[1]) : 8;
		String[] settings = args.length > 2
			? java.util.Arrays.copyOfRange(args, 2, args.length)
			: new String[]{"2,2,3,99", "3,2,3,99", "3,2,6,99", "3,2,9,99", "3,2,3,1"};
		System.out.printf(Locale.ROOT, "%-14s %10s  books/h with dialogue ticks per book of%n", "search,stairs,", "travel");
		System.out.printf(Locale.ROOT, "%-14s %10s %7s %7s %7s %7s%n", "railing,agility", "ticks/book", "3", "4", "5", "6");
		for (String s : settings)
		{
			String[] p = s.split(",");
			int search = Integer.parseInt(p[0]);
			MovementSettings ms = new MovementSettings(true, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
			LibraryGraph g = LibraryGraph.create(ms);
			double ticks = 0;
			double[] rate = new double[4];
			for (int i = 0; i < n; i++)
			{
				Layout layout = Layout.byId((int) ((long) i * LibraryData.LAYOUT_COUNT / n));
				RouteCosts rc = RouteCosts.build(g, layout, search);
				Solution sol = new PolicySolver(new TripTable(rc), threads, 1e-3, () -> false).solve(rc);
				ticks += sol.ticksPerBook(0) / n;
				for (int d = 0; d < 4; d++)
				{
					rate[d] += sol.booksPerHour(3 + d) / n;
				}
			}
			System.out.printf(Locale.ROOT, "%-14s %10.2f %7.0f %7.0f %7.0f %7.0f%n", s, ticks, rate[0], rate[1], rate[2], rate[3]);
		}
	}
}
