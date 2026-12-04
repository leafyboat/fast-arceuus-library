package com.fastarceuuslibrary.core.solver;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/**
 * Solves the library as an average-cost Markov decision process: minimise the long-run
 * average time per delivered book.
 *
 * <h3>Model</h3>
 * A <i>stage</i> starts when you ask customer {@code c} for a request while holding books {@code S}
 * (a 15-bit mask). The request {@code r} is uniform over the 15 books. Then:
 * <ul>
 *     <li>{@code r} in {@code S}: deliver at once, leaving {@code S \ r}.</li>
 *     <li>otherwise: pick a set {@code P} of missing books with {@code r} in {@code P}, search them in the
 *     best order and come back to {@code c}: {@code trip(c, c, P)}, leaving {@code (S | P) \ r}.</li>
 * </ul>
 * After delivering at {@code c} holding {@code S0}, choose the next customer {@code e != c} and,
 * optionally, books {@code P} to restock on the way: {@code trip(c, e, P)}. That is the
 * "do a lap now?" decision. Writing {@code h} for relative values and {@code g} for the optimal
 * time per book:
 * <pre>
 *   R(c, S0)  = min over e != c, P subset of ~S0 of  trip(c, e, P) + h(e, S0 | P)
 *   h(c, S) + g = 1/15 * sum over r of
 *                  r in S ? R(c, S \ r)
 *                         : min over P subset of ~S with r in P of  trip(c, c, P) + R(c, (S | P) \ r)
 * </pre>
 * Every action is searched exhaustively (3^15-sized subset enumeration per sweep), so the result is
 * the true optimum of the model, not a heuristic. Modified policy iteration with span bounds proves
 * convergence: {@code min(Th - h) <= g <= max(Th - h)}.
 * <p>
 * Dialogue time per book is constant across policies, so it is left out of the optimisation and
 * added only when reporting rates.
 */
public final class PolicySolver
{
	static final int N = RouteCosts.BOOKS;
	static final int FULL = HeldKarp.FULL;
	static final int SIZE = FULL + 1;
	static final int C = RouteCosts.CUSTOMERS;
	private static final int REF_CUSTOMER = 0;
	private static final int REF_STATE = FULL;

	/** Aperiodicity transform weight: customers must alternate, which can make the chain periodic. */
	private static final double TAU = 0.7;

	private final TripTable trips;
	private final int threads;
	private final double tolerance;
	private final BooleanSupplier cancelled;
	private final boolean allowLaps;

	private final double[][] h = new double[C][SIZE];
	private final double[][] u = new double[C][SIZE];
	private final double[][] r = new double[C][SIZE];
	/** Restock choice per (c, S0): {@code e << N | P}. */
	private final int[][] restockChoice = new int[C][SIZE];
	/** Forced-trip choice per (c, request, S): extra books Q (trip is Q | request). */
	private final char[][][] forcedChoice = new char[C][N][SIZE];

	private int improvementSweeps;
	private int evaluationSweeps;
	private double lowerBound;
	private double upperBound;

	/**
	 * @param tolerance stop when the optimal gain is pinned within this many half-ticks per book
	 * @param cancelled polled between sweeps; return true to abort (solve() then returns null)
	 */
	public PolicySolver(TripTable trips, int threads, double tolerance, BooleanSupplier cancelled)
	{
		this(trips, threads, tolerance, cancelled, true);
	}

	/**
	 * @param allowLaps when false, books may only be collected on trips forced by a request (no
	 *                  restocking between delivering and asking the next customer); for analysis
	 */
	public PolicySolver(TripTable trips, int threads, double tolerance, BooleanSupplier cancelled, boolean allowLaps)
	{
		this.allowLaps = allowLaps;
		this.trips = trips;
		this.threads = Math.max(1, threads);
		this.tolerance = tolerance;
		this.cancelled = cancelled;
	}

	public static Solution solve(RouteCosts rc, int threads)
	{
		return new PolicySolver(new TripTable(rc), threads, 1e-4, () -> false).solve(rc);
	}

	public Solution solve(RouteCosts rc)
	{
		long start = System.nanoTime();
		ExecutorService pool = threads > 1 ? Executors.newFixedThreadPool(threads, runnable ->
		{
			Thread t = new Thread(runnable, "fast-arceuus-library-solver");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY);
			return t;
		}) : null;
		try
		{
			initialiseHeuristic();
			boolean converged = false;
			for (int iter = 0; iter < 200; iter++)
			{
				if (cancelled.getAsBoolean())
				{
					return null;
				}
				improve(pool);
				improvementSweeps++;
				double[] span = span();
				lowerBound = span[0];
				upperBound = span[1];
				if (upperBound - lowerBound < tolerance)
				{
					converged = true;
					break;
				}
				applyTransform();
				// Evaluate the improved policy cheaply before improving again.
				for (int k = 0; k < 400; k++)
				{
					if ((k & 31) == 0 && cancelled.getAsBoolean())
					{
						return null;
					}
					evaluateFixed();
					evaluationSweeps++;
					double[] s = span();
					applyTransform();
					if (s[1] - s[0] < tolerance * 0.1)
					{
						break;
					}
				}
			}
			if (!converged)
			{
				// Make the stored restock values R and choices consistent with the final h.
				improve(pool);
				improvementSweeps++;
				double[] span = span();
				lowerBound = span[0];
				upperBound = span[1];
			}
		}
		finally
		{
			if (pool != null)
			{
				pool.shutdownNow();
			}
		}
		double gain = (lowerBound + upperBound) / 2;
		long elapsedMs = (System.nanoTime() - start) / 1_000_000;
		return new Solution(rc, trips, h, r, restockChoice, gain, lowerBound, upperBound,
			improvementSweeps, evaluationSweeps, elapsedMs);
	}

	/** Start from a sensible guess: value of missing books ~ proportional to how many are missing. */
	private void initialiseHeuristic()
	{
		for (int c = 0; c < C; c++)
		{
			for (int s = 0; s < SIZE; s++)
			{
				h[c][s] = 10.0 * (N - Integer.bitCount(s));
			}
		}
		double ref = h[REF_CUSTOMER][REF_STATE];
		for (int c = 0; c < C; c++)
		{
			for (int s = 0; s < SIZE; s++)
			{
				h[c][s] -= ref;
			}
		}
	}

	/** One full Bellman sweep: u = T h, recording the greedy choices. */
	private void improve(ExecutorService pool)
	{
		List<Callable<Void>> restockTasks = new ArrayList<>();
		for (int c = 0; c < C; c++)
		{
			final int cc = c;
			restockTasks.add(() ->
			{
				computeRestock(cc);
				return null;
			});
		}
		runAll(pool, restockTasks);

		List<Callable<Void>> forcedTasks = new ArrayList<>();
		for (int c = 0; c < C; c++)
		{
			for (int req = 0; req < N; req++)
			{
				final int cc = c;
				final int rr = req;
				forcedTasks.add(() ->
				{
					computeForced(cc, rr);
					return null;
				});
			}
		}
		runAll(pool, forcedTasks);

		for (int c = 0; c < C; c++)
		{
			assemble(c);
		}
	}

	private void computeRestock(int c)
	{
		double[] rc = r[c];
		int[] choice = restockChoice[c];
		for (int s0 = 0; s0 < SIZE; s0++)
		{
			int comp = allowLaps ? FULL & ~s0 : 0;
			double best = Double.MAX_VALUE;
			int bestChoice = 0;
			for (int e = 0; e < C; e++)
			{
				if (e == c)
				{
					continue;
				}
				int[] tr = trips.row(c, e);
				double[] he = h[e];
				int p = comp;
				while (true)
				{
					double v = tr[p] + he[s0 | p];
					if (v < best)
					{
						best = v;
						bestChoice = (e << N) | p;
					}
					if (p == 0)
					{
						break;
					}
					p = (p - 1) & comp;
				}
			}
			rc[s0] = best;
			choice[s0] = bestChoice;
		}
	}

	private void computeForced(int c, int req)
	{
		int rb = 1 << req;
		int[] tcc = trips.row(c, c);
		double[] rc = r[c];
		char[] choice = forcedChoice[c][req];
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
				double v = tcc[q | rb] + rc[s | q];
				if (v < best)
				{
					best = v;
					bestQ = q;
				}
				if (q == 0)
				{
					break;
				}
				q = (q - 1) & comp;
			}
			choice[s] = (char) bestQ;
		}
	}

	/** u(c, S) = mean over requests, using the current R and forced choices. */
	private void assemble(int c)
	{
		double[] rc = r[c];
		double[] uc = u[c];
		int[] tcc = trips.row(c, c);
		for (int s = 0; s < SIZE; s++)
		{
			double sum = 0;
			for (int req = 0; req < N; req++)
			{
				int rb = 1 << req;
				if ((s & rb) != 0)
				{
					sum += rc[s & ~rb];
				}
				else
				{
					int q = forcedChoice[c][req][s];
					sum += tcc[q | rb] + rc[s | q];
				}
			}
			uc[s] = sum / N;
		}
	}

	/** u = T_pi h for the stored (fixed) policy. */
	private void evaluateFixed()
	{
		for (int c = 0; c < C; c++)
		{
			double[] rc = r[c];
			int[] choice = restockChoice[c];
			for (int s0 = 0; s0 < SIZE; s0++)
			{
				int ch = choice[s0];
				int e = ch >>> N;
				int p = ch & FULL;
				rc[s0] = trips.trip(c, e, p) + h[e][s0 | p];
			}
		}
		for (int c = 0; c < C; c++)
		{
			assemble(c);
		}
	}

	/** {min, max} of u - h: bounds on the gain. */
	private double[] span()
	{
		double lo = Double.MAX_VALUE;
		double hi = -Double.MAX_VALUE;
		for (int c = 0; c < C; c++)
		{
			for (int s = 0; s < SIZE; s++)
			{
				double d = u[c][s] - h[c][s];
				if (d < lo)
				{
					lo = d;
				}
				if (d > hi)
				{
					hi = d;
				}
			}
		}
		return new double[]{lo, hi};
	}

	/** h <- (1 - tau) h + tau (u - u(ref)), keeping h(ref) = 0. */
	private void applyTransform()
	{
		double ref = u[REF_CUSTOMER][REF_STATE];
		for (int c = 0; c < C; c++)
		{
			double[] hc = h[c];
			double[] uc = u[c];
			for (int s = 0; s < SIZE; s++)
			{
				hc[s] = (1 - TAU) * hc[s] + TAU * (uc[s] - ref);
			}
		}
	}

	private static void runAll(ExecutorService pool, List<Callable<Void>> tasks)
	{
		if (pool == null)
		{
			for (Callable<Void> t : tasks)
			{
				try
				{
					t.call();
				}
				catch (Exception e)
				{
					throw new IllegalStateException(e);
				}
			}
			return;
		}
		try
		{
			for (Future<Void> f : pool.invokeAll(tasks))
			{
				f.get();
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Solver interrupted", e);
		}
		catch (ExecutionException e)
		{
			throw new IllegalStateException(e.getCause());
		}
	}
}
