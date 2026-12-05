package com.fastarceuuslibrary.core.solver;

/**
 * Exact long-run average time per book of a fixed strategy, using the same model as
 * {@link PolicySolver}. Used to compare the optimal policy against common player strategies.
 */
public final class PolicyEvaluator
{
	static final int N = RouteCosts.BOOKS;
	static final int FULL = HeldKarp.FULL;
	static final int SIZE = FULL + 1;
	static final int C = RouteCosts.CUSTOMERS;

	/** A strategy expressed as the same two decisions the optimal policy makes. */
	public interface Strategy
	{
		/** Books to collect (must include {@code request}) on a trip from and back to {@code c}. */
		int forcedTrip(int c, int inventory, int request);

		/** After delivering at {@code c}: {@code nextCustomer << 15 | booksToCollectOnTheWay}. */
		int restock(int c, int inventory);
	}

	private PolicyEvaluator()
	{
	}

	/** @return average half-ticks per book (excluding dialogue) */
	public static double evaluate(TripTable trips, Strategy strategy, double tolerance)
	{
		int[][] restockChoice = new int[C][SIZE];
		char[][][] forced = new char[C][N][SIZE];
		for (int c = 0; c < C; c++)
		{
			for (int s = 0; s < SIZE; s++)
			{
				restockChoice[c][s] = strategy.restock(c, s);
				for (int r = 0; r < N; r++)
				{
					if ((s & (1 << r)) == 0)
					{
						int p = strategy.forcedTrip(c, s, r);
						if ((p & (1 << r)) == 0 || (p & s) != 0)
						{
							throw new IllegalArgumentException("Strategy trip must include the request and only missing books");
						}
						forced[c][r][s] = (char) (p & ~(1 << r));
					}
				}
			}
		}

		double[][] h = new double[C][SIZE];
		double[][] u = new double[C][SIZE];
		double[][] rv = new double[C][SIZE];
		final double tau = 0.7;
		for (int iter = 0; iter < 100_000; iter++)
		{
			for (int c = 0; c < C; c++)
			{
				for (int s0 = 0; s0 < SIZE; s0++)
				{
					int ch = restockChoice[c][s0];
					int e = ch >>> N;
					int p = ch & FULL;
					rv[c][s0] = trips.trip(c, e, p) + h[e][s0 | p];
				}
			}
			double lo = Double.MAX_VALUE;
			double hi = -Double.MAX_VALUE;
			for (int c = 0; c < C; c++)
			{
				int[] tcc = trips.row(c, c);
				for (int s = 0; s < SIZE; s++)
				{
					double sum = 0;
					for (int r = 0; r < N; r++)
					{
						int rb = 1 << r;
						if ((s & rb) != 0)
						{
							sum += rv[c][s & ~rb];
						}
						else
						{
							int q = forced[c][r][s];
							sum += tcc[q | rb] + rv[c][s | q];
						}
					}
					u[c][s] = sum / N;
					double d = u[c][s] - h[c][s];
					lo = Math.min(lo, d);
					hi = Math.max(hi, d);
				}
			}
			if (hi - lo < tolerance)
			{
				return (lo + hi) / 2;
			}
			double ref = u[0][FULL];
			for (int c = 0; c < C; c++)
			{
				for (int s = 0; s < SIZE; s++)
				{
					h[c][s] = (1 - tau) * h[c][s] + tau * (u[c][s] - ref);
				}
			}
		}
		throw new IllegalStateException("Policy evaluation did not converge");
	}

	/** Nearest other customer, no restocking. */
	public static int nearestOther(TripTable trips, int c)
	{
		int best = -1;
		int bestCost = Integer.MAX_VALUE;
		for (int e = 0; e < C; e++)
		{
			if (e != c && trips.trip(c, e, 0) < bestCost)
			{
				bestCost = trips.trip(c, e, 0);
				best = e;
			}
		}
		return best;
	}

	/** Fetch only the requested book. */
	public static Strategy naive(TripTable trips)
	{
		return new Strategy()
		{
			@Override
			public int forcedTrip(int c, int inventory, int request)
			{
				return 1 << request;
			}

			@Override
			public int restock(int c, int inventory)
			{
				return nearestOther(trips, c) << N;
			}
		};
	}

	/** Whenever a trip is forced, collect every missing book (the OSRS Wiki's RuneLite strategy). */
	public static Strategy collectAll(TripTable trips)
	{
		return new Strategy()
		{
			@Override
			public int forcedTrip(int c, int inventory, int request)
			{
				return FULL & ~inventory;
			}

			@Override
			public int restock(int c, int inventory)
			{
				return nearestOther(trips, c) << N;
			}
		};
	}

	/**
	 * Fetch the requested book and grab any missing book whose detour (extra time including the search)
	 * is at most {@code maxDetour} half-ticks, added greedily cheapest-first.
	 */
	public static Strategy grabNearby(TripTable trips, int maxDetour)
	{
		return new Strategy()
		{
			@Override
			public int forcedTrip(int c, int inventory, int request)
			{
				int[] tcc = trips.row(c, c);
				int p = 1 << request;
				while (true)
				{
					int missing = FULL & ~inventory & ~p;
					int bestBook = -1;
					int bestDelta = Integer.MAX_VALUE;
					for (int m = missing; m != 0; m &= m - 1)
					{
						int b = Integer.numberOfTrailingZeros(m);
						int delta = tcc[p | (1 << b)] - tcc[p];
						if (delta < bestDelta)
						{
							bestDelta = delta;
							bestBook = b;
						}
					}
					if (bestBook < 0 || bestDelta > maxDetour)
					{
						return p;
					}
					p |= 1 << bestBook;
				}
			}

			@Override
			public int restock(int c, int inventory)
			{
				return nearestOther(trips, c) << N;
			}
		};
	}

	/** Follow a solved policy exactly. */
	public static Strategy optimal(Solution solution, TripTable trips)
	{
		return new Strategy()
		{
			@Override
			public int forcedTrip(int c, int inventory, int request)
			{
				return PolicyEvaluator.forcedTrip(solution, trips, c, inventory, request);
			}

			@Override
			public int restock(int c, int inventory)
			{
				return solution.restockCustomer(c, inventory) << N | solution.restockBooks(c, inventory);
			}
		};
	}

	/** The solved policy's books (including the request) for a trip that starts and ends at {@code c}. */
	public static int forcedTrip(Solution solution, TripTable trips, int c, int inventory, int request)
	{
		int rb = 1 << request;
		int s = inventory & FULL & ~rb;
		int comp = FULL & ~s & ~rb;
		int[] tcc = trips.row(c, c);
		double best = Double.MAX_VALUE;
		int bestQ = 0;
		int q = comp;
		while (true)
		{
			double v = tcc[q | rb] + solution.restockValue(c, s | q);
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
		return bestQ | rb;
	}
}
