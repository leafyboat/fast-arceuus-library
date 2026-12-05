package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.solver.PolicyEvaluator;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Simulator;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Offline research tool: solves many layouts exactly and compares the optimal policy with common
 * player strategies under identical assumptions. Writes a markdown report.
 * <p>
 * Usage: {@code ./gradlew analyze -Pargs="--layouts 24 --agility 99 --threads 4 --out docs/analysis/report.md"}
 */
public class StrategyAnalysis
{
	public static void main(String[] args) throws IOException
	{
		int layouts = 24;
		int agility = 99;
		int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
		int searchTicks = Timing.SEARCH;
		int dialogueTicks = Timing.DIALOGUE_PER_BOOK;
		int simRequests = 200_000;
		String out = null;
		for (int i = 0; i < args.length; i++)
		{
			switch (args[i])
			{
				case "--layouts":
					layouts = Integer.parseInt(args[++i]);
					break;
				case "--agility":
					agility = Integer.parseInt(args[++i]);
					break;
				case "--threads":
					threads = Integer.parseInt(args[++i]);
					break;
				case "--search":
					searchTicks = Integer.parseInt(args[++i]);
					break;
				case "--dialogue":
					dialogueTicks = Integer.parseInt(args[++i]);
					break;
				case "--sim":
					simRequests = Integer.parseInt(args[++i]);
					break;
				case "--out":
					out = args[++i];
					break;
				default:
					if (!args[i].isEmpty())
					{
						throw new IllegalArgumentException("Unknown argument " + args[i]);
					}
			}
		}
		layouts = Math.min(layouts, LibraryData.LAYOUT_COUNT);

		MovementSettings movement = new MovementSettings(true, Timing.STAIRS, Timing.RAILING, agility);
		LibraryGraph graph = LibraryGraph.create(movement);

		String[] names = {"Optimal (this plugin)", "Optimal, no proactive laps", "Collect all missing when forced",
			"Grab nearby (detour <= 5 ticks)", "Naive (requested book only)"};
		Map<String, List<Double>> results = new LinkedHashMap<>();
		for (String n : names)
		{
			results.put(n, new ArrayList<>());
		}
		long totalSolveMs = 0;
		Simulator.Stats agg = null;
		List<Simulator.Stats> sims = new ArrayList<>();

		for (int i = 0; i < layouts; i++)
		{
			int id = (int) ((long) i * LibraryData.LAYOUT_COUNT / layouts);
			Layout layout = Layout.byId(id);
			RouteCosts rc = RouteCosts.build(graph, layout, searchTicks);
			TripTable trips = new TripTable(rc);

			Solution opt = new PolicySolver(trips, threads, 1e-3, () -> false, true).solve(rc);
			Solution noLaps = new PolicySolver(trips, threads, 1e-3, () -> false, false).solve(rc);
			totalSolveMs += opt.getSolveMillis();
			double collectAll = PolicyEvaluator.evaluate(trips, PolicyEvaluator.collectAll(trips), 1e-3);
			double nearby = PolicyEvaluator.evaluate(trips, PolicyEvaluator.grabNearby(trips, 2 * searchTicks + 10), 1e-3);
			double naive = PolicyEvaluator.evaluate(trips, PolicyEvaluator.naive(trips), 1e-3);

			double[] gains = {opt.getGain(), noLaps.getGain(), collectAll, nearby, naive};
			for (int k = 0; k < names.length; k++)
			{
				results.get(names[k]).add(gains[k]);
			}
			Simulator.Stats st = Simulator.run(trips, PolicyEvaluator.optimal(opt), simRequests, 1000, id);
			sims.add(st);
			System.out.printf(Locale.ROOT, "layout %4d  optimal %.2f  noLaps %.2f  collectAll %.2f  nearby %.2f  naive %.2f ticks/book  (sim %.2f, solve %d ms)%n",
				id, gains[0] / 2, gains[1] / 2, gains[2] / 2, gains[3] / 2, gains[4] / 2, st.halfTicksPerBook() / 2, opt.getSolveMillis());
		}

		StringBuilder md = new StringBuilder();
		md.append(String.format(Locale.ROOT, "# Strategy comparison (agility %d, %d layouts)%n%n", agility, layouts));
		md.append(String.format(Locale.ROOT, "Assumptions: tick-perfect play with the measured action times (`core/Timing`): "
				+ "running, every run rounded up to whole ticks, stairs %d ticks, railing jump %d ticks (+%d from the top floor), "
				+ "bookcase search %d ticks, dialogue %d ticks per book (constant, added to every strategy). "
				+ "Layouts sampled evenly from all %d. "
				+ "Values are exact long-run averages under the model (`PolicyEvaluator`), not simulations.%n%n",
			movement.getStairTicks(), movement.getRailingTicks(), Timing.RAILING_PER_EXTRA_FLOOR, searchTicks, dialogueTicks,
			LibraryData.LAYOUT_COUNT));
		md.append("| Strategy | Travel ticks/book (mean) | min | max | Books/hour (mean) | vs optimal |\n");
		md.append("|---|---|---|---|---|---|\n");
		double optMean = mean(results.get(names[0]));
		for (String n : names)
		{
			List<Double> v = results.get(n);
			double m = mean(v);
			md.append(String.format(Locale.ROOT, "| %s | %.2f | %.2f | %.2f | %.0f | %+.1f%% time |%n",
				n, m / 2, min(v) / 2, max(v) / 2, 6000.0 / (m / 2 + dialogueTicks), 100.0 * (m - optMean) / optMean));
		}

		// Behaviour of the optimal policy, pooled over layouts.
		long requests = 0, instant = 0, forced = 0, extra = 0, laps = 0, lapBooks = 0;
		long[] inv = new long[16];
		long[] missLap = new long[16];
		long[] missAfter = new long[16];
		for (Simulator.Stats st : sims)
		{
			requests += st.requests;
			instant += st.instantDeliveries;
			forced += st.forcedTrips;
			extra += st.extraBooksOnForcedTrips;
			laps += st.laps;
			lapBooks += st.lapBooks;
			for (int k = 0; k <= 15; k++)
			{
				inv[k] += st.inventoryAtRequest[k];
				missLap[k] += st.missingWhenLapping[k];
				missAfter[k] += st.missingAfterDelivery[k];
			}
		}
		md.append(String.format(Locale.ROOT, "%n## How the optimal policy behaves%n%n"));
		md.append(String.format(Locale.ROOT, "- Requests already in inventory: **%.1f%%**%n", 100.0 * instant / requests));
		md.append(String.format(Locale.ROOT, "- Forced trips: %.1f%% of requests, collecting **%.2f** extra books on average%n",
			100.0 * forced / requests, (double) extra / Math.max(1, forced)));
		md.append(String.format(Locale.ROOT, "- Proactive laps (after delivering, before asking): %.1f%% of deliveries, %.2f books per lap%n",
			100.0 * laps / requests, (double) lapBooks / Math.max(1, laps)));
		md.append(String.format(Locale.ROOT, "- Mean books held when asking: %.2f%n%n", meanHist(inv)));
		md.append("| Books missing after a delivery | Share of deliveries | Lap taken |\n|---|---|---|\n");
		for (int k = 0; k <= 15; k++)
		{
			if (missAfter[k] == 0)
			{
				continue;
			}
			md.append(String.format(Locale.ROOT, "| %d | %.1f%% | %.1f%% |%n", k, 100.0 * missAfter[k] / requests,
				100.0 * missLap[k] / missAfter[k]));
		}
		md.append(String.format(Locale.ROOT, "%nMean solve time per layout: %d ms (%d threads).%n", totalSolveMs / layouts, threads));

		System.out.println();
		System.out.println(md);
		if (out != null)
		{
			Path path = Paths.get(out);
			if (path.getParent() != null)
			{
				Files.createDirectories(path.getParent());
			}
			try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8)))
			{
				w.print(md);
			}
		}
	}

	private static double mean(List<Double> v)
	{
		return v.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
	}

	private static double min(List<Double> v)
	{
		return v.stream().mapToDouble(Double::doubleValue).min().orElse(Double.NaN);
	}

	private static double max(List<Double> v)
	{
		return v.stream().mapToDouble(Double::doubleValue).max().orElse(Double.NaN);
	}

	private static double meanHist(long[] hist)
	{
		long n = 0;
		long sum = 0;
		for (int k = 0; k < hist.length; k++)
		{
			n += hist[k];
			sum += (long) k * hist[k];
		}
		return (double) sum / n;
	}
}
