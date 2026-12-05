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
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ForkJoinPool;
import java.util.stream.IntStream;

/**
 * Offline research tool: which parts of the player's state change the optimal decisions, rather than
 * only the speed? Writes a markdown report.
 * <ol>
 *     <li><b>Session length.</b> The exact optimum for a session of exactly K deliveries, by backward
 *     induction over the books still to deliver, against the plugin's long-run policy over the same K.</li>
 *     <li><b>Conditions.</b> Solve under another Agility level, walking, or slower searches, then play
 *     the baseline policy under those costs and that policy under the baseline's. The loss is what
 *     modelling the factor is worth.</li>
 *     <li><b>Run energy.</b> The baseline policy's energy budget, and the rate once energy runs out.</li>
 * </ol>
 * Usage: {@code ./gradlew tool -Pmain=StateFactors -Pargs="--layouts 24 --threads 8 --out docs/analysis/state-factors.md"}
 */
public class StateFactors
{
	private static final int N = RouteCosts.BOOKS;
	private static final int FULL = (1 << N) - 1;
	private static final int SIZE = FULL + 1;
	private static final int C = RouteCosts.CUSTOMERS;
	private static final int[] SESSION_BOOKS = {10, 30, 90, 180, 360};
	private static final int AGILITY = 99;

	// Run energy, from game-mechanics.md "Run energy": units per tick, 10,000 units = 100%.
	private static final double FULL_ENERGY = 10_000;
	private static final double STAMINA_DRAIN = 0.3;
	private static final double GRACEFUL_REGEN = 1.3;

	private static final int BASE = 0;
	private static final int WALK = 3;

	private static final class Variant
	{
		final String name;
		final boolean running;
		final int agility;
		final int search;

		Variant(String name, boolean running, int agility, int search)
		{
			this.name = name;
			this.running = running;
			this.agility = agility;
			this.search = search;
		}
	}

	public static void main(String[] args) throws Exception
	{
		int layouts = 24;
		int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
		int simRequests = 200_000;
		String out = null;
		for (int i = 0; i < args.length; i++)
		{
			switch (args[i])
			{
				case "--layouts":
					layouts = Integer.parseInt(args[++i]);
					break;
				case "--threads":
					threads = Integer.parseInt(args[++i]);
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
		int dialogue = Timing.DIALOGUE_PER_BOOK;
		int kMax = SESSION_BOOKS[SESSION_BOOKS.length - 1];

		Variant[] variants = {
			new Variant("Running, Agility 99 (baseline)", true, AGILITY, Timing.SEARCH),
			new Variant("Agility 1 (no railings)", true, 1, Timing.SEARCH),
			new Variant("Agility 52 (middle-floor railing only)", true, 52, Timing.SEARCH),
			new Variant("Walking, Agility 99", false, AGILITY, Timing.SEARCH),
			new Variant("Searches take " + (Timing.SEARCH + 1) + " ticks", true, AGILITY, Timing.SEARCH + 1),
			new Variant("Searches take " + (Timing.SEARCH + 2) + " ticks", true, AGILITY, Timing.SEARCH + 2),
		};
		int v = variants.length;
		Map<String, LibraryGraph> graphs = new HashMap<>();

		List<List<Double>> opt = lists(v);
		List<List<Double>> baseHere = lists(v);
		List<List<Double>> ownAtBase = lists(v);
		long[] requests = new long[v];
		long[] laps = new long[v];
		long[] forced = new long[v];
		long[] extra = new long[v];
		double[] held = new double[v];
		long[] heldAtLeast14 = new long[v];
		List<double[][]> sessions = new ArrayList<>();

		ForkJoinPool pool = new ForkJoinPool(threads);
		for (int i = 0; i < layouts; i++)
		{
			int id = (int) ((long) i * LibraryData.LAYOUT_COUNT / layouts);
			Layout layout = Layout.byId(id);
			TripTable[] trips = new TripTable[v];
			Solution[] sols = new Solution[v];
			for (int k = 0; k < v; k++)
			{
				Variant variant = variants[k];
				LibraryGraph graph = graphs.computeIfAbsent(variant.running + "/" + variant.agility, key ->
					LibraryGraph.create(new MovementSettings(variant.running, Timing.STAIRS, Timing.RAILING, variant.agility)));
				RouteCosts rc = RouteCosts.build(graph, layout, variant.search);
				trips[k] = new TripTable(rc);
				sols[k] = new PolicySolver(trips[k], 1e-3, () -> false, true).solve();
			}
			PolicyEvaluator.Strategy base = PolicyEvaluator.optimal(sols[BASE], trips[BASE]);
			for (int k = 0; k < v; k++)
			{
				PolicyEvaluator.Strategy own = PolicyEvaluator.optimal(sols[k], trips[k]);
				opt.get(k).add(sols[k].getGain());
				if (k != BASE)
				{
					baseHere.get(k).add(PolicyEvaluator.evaluate(trips[k], base, 1e-3));
					ownAtBase.get(k).add(PolicyEvaluator.evaluate(trips[BASE], own, 1e-3));
				}
				Simulator.Stats st = Simulator.run(trips[k], own, simRequests, 1000, id);
				requests[k] += st.requests;
				laps[k] += st.laps;
				forced[k] += st.forcedTrips;
				extra[k] += st.extraBooksOnForcedTrips;
				for (int n = 0; n <= N; n++)
				{
					held[k] += (double) n * st.inventoryAtRequest[n];
					if (n >= 14)
					{
						heldAtLeast14[k] += st.inventoryAtRequest[n];
					}
				}
			}

			TripTable baseTrips = trips[BASE];
			Solution baseSol = sols[BASE];
			int horizon = kMax;
			sessions.add(pool.submit(() -> session(baseTrips, baseSol, horizon)).get());
			System.out.printf(Locale.ROOT, "layout %4d  baseline %.2f ticks/book, session loss at %d books %.1f ticks%n",
				id, baseSol.getGain() / 2, kMax, (sessions.get(i)[kMax][0] - sessions.get(i)[kMax][1]) / 2);
		}
		pool.shutdown();

		double baseTicks = mean(opt.get(BASE)) / 2 + dialogue;
		StringBuilder md = new StringBuilder();
		md.append(String.format(Locale.ROOT, "# Player-state factors (%d layouts)%n%n", layouts));
		md.append(String.format(Locale.ROOT, "Generated by `StateFactors`. Baseline: running at Agility %d with the measured action "
				+ "times (`core/Timing`), tick-perfect play, dialogue %d ticks per book. Layouts sampled evenly from all %d. "
				+ "Times are exact under the model (backward induction and `PolicyEvaluator`). Behaviour columns come from "
				+ "simulating %,d requests per layout. See D-018 for what the results mean for the plugin.%n%n",
			AGILITY, dialogue, LibraryData.LAYOUT_COUNT, simRequests));

		// Session length.
		md.append(String.format(Locale.ROOT, "## Session length%n%n"));
		md.append("The plugin's policy minimises the long-run time per book, as if play never stopped. Here it plays a "
			+ "session of exactly K deliveries, starting with nothing held, against the exact optimum for that K.\n\n");
		md.append("| Books in the session | Minutes | Time lost (mean) | min | max | Books lost | Share of the session "
			+ "| Books held at the end: plugin | knowing the end |\n");
		md.append("|---|---|---|---|---|---|---|---|---|\n");
		for (int k : SESSION_BOOKS)
		{
			List<Double> gaps = new ArrayList<>();
			double optTime = 0;
			double share = 0;
			double heldPlugin = 0;
			double heldAware = 0;
			for (double[][] s : sessions)
			{
				gaps.add((s[k][0] - s[k][1]) / 2);
				optTime += s[k][1] / 2 + k * dialogue;
				share += (s[k][0] - s[k][1]) / (s[k][1] + 2.0 * k * dialogue);
				heldPlugin += s[k][2];
				heldAware += s[k][3];
			}
			int n = sessions.size();
			md.append(String.format(Locale.ROOT, "| %d | %.0f | %.1f ticks | %.1f | %.1f | %.2f | %.2f%% | %.1f | %.1f |%n",
				k, optTime / n * 0.6 / 60, mean(gaps), min(gaps), max(gaps), mean(gaps) / baseTicks, 100 * share / n,
				heldPlugin / n, heldAware / n));
		}
		double finalGap = 0;
		for (double[][] s : sessions)
		{
			finalGap += (s[kMax][0] - s[kMax][1]) / 2 / sessions.size();
		}
		int settled = kMax;
		for (int k = kMax; k >= 1; k--)
		{
			double g = 0;
			for (double[][] s : sessions)
			{
				g += (s[k][0] - s[k][1]) / 2 / sessions.size();
			}
			if (Math.abs(g - finalGap) > 0.1)
			{
				break;
			}
			settled = k;
		}
		md.append(String.format(Locale.ROOT, "%nThe loss stays within 0.1 tick of its final value from %d books on: longer "
			+ "sessions lose nothing more, so the two policies differ only in the last books of a session. Minutes are "
			+ "for the session-aware optimum at 0.6 s per tick.%n%n", settled));

		// Conditions.
		md.append(String.format(Locale.ROOT, "## Conditions%n%n"));
		md.append("Each row is solved exactly for its conditions. \"Baseline policy played here\" is the extra time per book "
			+ "if the baseline's decisions are followed under that row's conditions; \"This policy at baseline\" is the "
			+ "reverse. A loss near zero means the factor changes the speed, not the decisions.\n\n");
		md.append("| Conditions | Travel ticks/book | Books/hour | Baseline policy played here (mean, max) "
			+ "| This policy at baseline (mean, max) | Laps per delivery | Extra books per forced trip | Books held when asking |\n");
		md.append("|---|---|---|---|---|---|---|---|\n");
		for (int k = 0; k < v; k++)
		{
			double g = mean(opt.get(k));
			String here = "-";
			String back = "-";
			if (k != BASE)
			{
				here = lossCell(baseHere.get(k), opt.get(k), dialogue);
				back = lossCell(ownAtBase.get(k), opt.get(BASE), dialogue);
			}
			md.append(String.format(Locale.ROOT, "| %s | %.2f | %.0f | %s | %s | %.3f | %.2f | %.2f |%n",
				variants[k].name, g / 2, 6000.0 / (g / 2 + dialogue), here, back, (double) laps[k] / requests[k],
				(double) extra[k] / Math.max(1, forced[k]), held[k] / requests[k]));
		}
		md.append(String.format(Locale.ROOT, "%nThe baseline policy holds 14 or more books at %.1f%% of requests.%n%n",
			100.0 * heldAtLeast14[BASE] / requests[BASE]));

		// Run energy.
		double runTicks = (mean(baseHere.get(WALK)) - mean(opt.get(BASE))) / 2;
		double otherTicks = baseTicks - runTicks;
		double drain = 60 * (1 - AGILITY / 300.0);
		double regen = Math.floor(AGILITY / 10.0) + 15;
		md.append(String.format(Locale.ROOT, "## Run energy%n%n"));
		md.append(String.format(Locale.ROOT, "Under the baseline policy a book takes %.2f ticks: %.2f running and %.2f not running "
				+ "(searches, stairs, railings, dialogue). Running time is the extra time the same decisions take walking. "
				+ "Energy per book at Agility %d and 0 kg, with the formulas in game-mechanics.md, counting stairs and "
				+ "railings as not running:%n%n",
			baseTicks, runTicks, otherTicks, AGILITY));
		md.append("| Kit | Drain | Regeneration | Net per book | Full energy lasts |\n|---|---|---|---|---|\n");
		String[] kits = {"Nothing", "Full graceful", "Stamina effect", "Stamina effect and full graceful"};
		double[] kitDrain = {drain, drain, drain * STAMINA_DRAIN, drain * STAMINA_DRAIN};
		double[] kitRegen = {regen, regen * GRACEFUL_REGEN, regen, regen * GRACEFUL_REGEN};
		for (int k = 0; k < kits.length; k++)
		{
			double d = kitDrain[k] * runTicks;
			double g = kitRegen[k] * otherTicks;
			double net = d - g;
			String lasts = net > 0
				? String.format(Locale.ROOT, "%.0f books (%.0f min)", FULL_ENERGY / net, FULL_ENERGY / net * baseTicks * 0.6 / 60)
				: "indefinitely";
			md.append(String.format(Locale.ROOT, "| %s | %.0f units | %.0f units | %.2f%% | %s |%n", kits[k], d, g, net / 100, lasts));
		}
		double walkTicks = mean(opt.get(WALK)) / 2 + dialogue;
		double factor = (drain + regen) / (drain + 2 * regen);
		double gRegen = regen * GRACEFUL_REGEN;
		double factorGraceful = (drain + gRegen) / (drain + 2 * gRegen);
		md.append(String.format(Locale.ROOT, "%nOnce energy runs out, running is limited by regeneration. With d units drained "
				+ "per running tick and g regenerated per other tick, staying in balance makes every tile and every "
				+ "standing tick cost (d + g) / (d + 2g) of its walking time. Relative costs are then those of walking, so "
				+ "the walking policy is the optimum, and the rate is the walking rate (%.2f ticks per book) scaled by "
				+ "that factor: %.3f, or %.0f books/hour, without graceful; %.3f, or %.0f books/hour, with it.%n",
			walkTicks, factor, 6000.0 / (walkTicks * factor), factorGraceful, 6000.0 / (walkTicks * factorGraceful)));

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

	/**
	 * Backward induction over the books still to deliver, starting from asking a customer with nothing
	 * held (mean over customers). R_k(c, S0): time to deliver k more books just after delivering at c
	 * holding S0, including the restock trip and the next ask. H_k(c, S): the same when about to ask c
	 * holding S. R_0 = 0, because the session ends at the last delivery. B tracks the expected number
	 * of books still held at the end.
	 *
	 * @return per k: {plugin's policy time, optimal time, plugin's books held at the end, optimal's}, half-ticks
	 */
	private static double[][] session(TripTable trips, Solution sol, int kMax)
	{
		char[][][] fixedForced = new char[C][N][SIZE];
		IntStream.range(0, C * N).parallel().forEach(t ->
		{
			int c = t / N;
			int r = t % N;
			int rb = 1 << r;
			for (int s = 0; s < SIZE; s++)
			{
				if ((s & rb) == 0)
				{
					fixedForced[c][r][s] = (char) (PolicyEvaluator.forcedTrip(sol, trips, c, s, r) & ~rb);
				}
			}
		});

		double[][] rOpt = new double[C][SIZE];
		double[][] rOptB = new double[C][SIZE];
		double[][] rFix = new double[C][SIZE];
		double[][] rFixB = new double[C][SIZE];
		for (int c = 0; c < C; c++)
		{
			for (int s = 0; s < SIZE; s++)
			{
				rOptB[c][s] = Integer.bitCount(s);
				rFixB[c][s] = Integer.bitCount(s);
			}
		}
		double[][] hOpt = new double[C][SIZE];
		double[][] hOptB = new double[C][SIZE];
		double[][] hFix = new double[C][SIZE];
		double[][] hFixB = new double[C][SIZE];
		double[][][] fv = new double[C][N][SIZE];
		double[][][] fb = new double[C][N][SIZE];

		double[][] out = new double[kMax + 1][4];
		for (int k = 1; k <= kMax; k++)
		{
			// Exact optimum for k books.
			double[][] rPrev = rOpt;
			double[][] rPrevB = rOptB;
			IntStream.range(0, C * N).parallel().forEach(t ->
			{
				int c = t / N;
				int r = t % N;
				int rb = 1 << r;
				int[] tcc = trips.row(c, c);
				double[] rp = rPrev[c];
				double[] v = fv[c][r];
				double[] b = fb[c][r];
				for (int s = 0; s < SIZE; s++)
				{
					if ((s & rb) != 0)
					{
						continue;
					}
					int comp = FULL & ~s & ~rb;
					double best = Double.MAX_VALUE;
					int bestQ = 0;
					int q = comp;
					while (true)
					{
						double x = tcc[q | rb] + rp[s | q];
						if (x < best)
						{
							best = x;
							bestQ = q;
						}
						if (q == 0)
						{
							break;
						}
						q = (q - 1) & comp;
					}
					v[s] = best;
					b[s] = rPrevB[c][s | bestQ];
				}
			});
			IntStream.range(0, C).parallel().forEach(c -> assemble(rPrev[c], rPrevB[c], fv[c], fb[c], hOpt[c], hOptB[c]));
			double[][] rNew = new double[C][SIZE];
			double[][] rNewB = new double[C][SIZE];
			IntStream.range(0, C * SIZE).parallel().forEach(t ->
			{
				int c = t / SIZE;
				int s0 = t % SIZE;
				int comp = FULL & ~s0;
				double best = Double.MAX_VALUE;
				double bestB = 0;
				for (int e = 0; e < C; e++)
				{
					if (e == c)
					{
						continue;
					}
					int[] tr = trips.row(c, e);
					int p = comp;
					while (true)
					{
						double x = tr[p] + hOpt[e][s0 | p];
						if (x < best)
						{
							best = x;
							bestB = hOptB[e][s0 | p];
						}
						if (p == 0)
						{
							break;
						}
						p = (p - 1) & comp;
					}
				}
				rNew[c][s0] = best;
				rNewB[c][s0] = bestB;
			});
			rOpt = rNew;
			rOptB = rNewB;

			// The plugin's long-run policy over the same k books.
			double[][] fPrev = rFix;
			double[][] fPrevB = rFixB;
			IntStream.range(0, C * N).parallel().forEach(t ->
			{
				int c = t / N;
				int r = t % N;
				int rb = 1 << r;
				int[] tcc = trips.row(c, c);
				char[] fq = fixedForced[c][r];
				for (int s = 0; s < SIZE; s++)
				{
					if ((s & rb) == 0)
					{
						int q = fq[s];
						fv[c][r][s] = tcc[q | rb] + fPrev[c][s | q];
						fb[c][r][s] = fPrevB[c][s | q];
					}
				}
			});
			IntStream.range(0, C).parallel().forEach(c -> assemble(fPrev[c], fPrevB[c], fv[c], fb[c], hFix[c], hFixB[c]));
			double[][] fNew = new double[C][SIZE];
			double[][] fNewB = new double[C][SIZE];
			for (int c = 0; c < C; c++)
			{
				for (int s0 = 0; s0 < SIZE; s0++)
				{
					int e = sol.restockCustomer(c, s0);
					int p = sol.restockBooks(c, s0);
					fNew[c][s0] = trips.trip(c, e, p) + hFix[e][s0 | p];
					fNewB[c][s0] = hFixB[e][s0 | p];
				}
			}
			rFix = fNew;
			rFixB = fNewB;

			for (int c = 0; c < C; c++)
			{
				out[k][0] += hFix[c][0] / C;
				out[k][1] += hOpt[c][0] / C;
				out[k][2] += hFixB[c][0] / C;
				out[k][3] += hOptB[c][0] / C;
			}
		}
		return out;
	}

	/** H(c, S) = mean over requests: held ones are delivered at once, missing ones use the trip values. */
	private static void assemble(double[] rPrev, double[] rPrevB, double[][] fv, double[][] fb, double[] h, double[] hb)
	{
		for (int s = 0; s < SIZE; s++)
		{
			double sum = 0;
			double sumB = 0;
			for (int r = 0; r < N; r++)
			{
				int rb = 1 << r;
				if ((s & rb) != 0)
				{
					sum += rPrev[s & ~rb];
					sumB += rPrevB[s & ~rb];
				}
				else
				{
					sum += fv[r][s];
					sumB += fb[r][s];
				}
			}
			h[s] = sum / N;
			hb[s] = sumB / N;
		}
	}

	private static String lossCell(List<Double> played, List<Double> optimal, int dialogue)
	{
		double sum = 0;
		double max = 0;
		for (int i = 0; i < played.size(); i++)
		{
			double loss = 100 * (played.get(i) - optimal.get(i)) / (optimal.get(i) + 2.0 * dialogue);
			sum += loss;
			max = Math.max(max, loss);
		}
		return String.format(Locale.ROOT, "+%.2f%% (%.2f%%)", sum / played.size(), max);
	}

	private static List<List<Double>> lists(int n)
	{
		List<List<Double>> out = new ArrayList<>();
		for (int i = 0; i < n; i++)
		{
			out.add(new ArrayList<>());
		}
		return out;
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
}
