package com.fastarceuuslibrary.core.solver;

import java.util.Random;

/** Monte Carlo playthrough of a strategy under the solver's model; collects behaviour statistics. */
public final class Simulator
{
	static final int N = RouteCosts.BOOKS;
	static final int FULL = HeldKarp.FULL;

	private Simulator()
	{
	}

	public static final class Stats
	{
		public long requests;
		public long halfTicks;
		/** Requests already in the inventory when asked. */
		public long instantDeliveries;
		public long forcedTrips;
		/** Books collected on forced trips in addition to the request itself. */
		public long extraBooksOnForcedTrips;
		/** Restocking laps between delivering and asking the next customer. */
		public long laps;
		public long lapBooks;
		/** Histogram of books held when a request is made, index = count (0..15). */
		public final long[] inventoryAtRequest = new long[N + 1];
		/** Histogram of books missing at the moment a lap is chosen. */
		public final long[] missingWhenLapping = new long[N + 1];
		/** Histogram of books missing after a delivery, counting all deliveries. */
		public final long[] missingAfterDelivery = new long[N + 1];

		public double halfTicksPerBook()
		{
			return (double) halfTicks / requests;
		}
	}

	/**
	 * @param warmup requests simulated before statistics start (lets the inventory reach steady state)
	 */
	public static Stats run(TripTable trips, PolicyEvaluator.Strategy strategy, int requests, int warmup, long seed)
	{
		Random rng = new Random(seed);
		Stats st = new Stats();
		int c = 0;
		int s = 0;
		for (int i = 0; i < warmup + requests; i++)
		{
			boolean record = i >= warmup;
			int r = rng.nextInt(N);
			int rb = 1 << r;
			long cost = 0;
			if (record)
			{
				st.requests++;
				st.inventoryAtRequest[Integer.bitCount(s)]++;
			}
			if ((s & rb) != 0)
			{
				s &= ~rb;
				if (record)
				{
					st.instantDeliveries++;
				}
			}
			else
			{
				int p = strategy.forcedTrip(c, s, r);
				cost += trips.trip(c, c, p);
				s = (s | p) & ~rb;
				if (record)
				{
					st.forcedTrips++;
					st.extraBooksOnForcedTrips += Integer.bitCount(p) - 1;
				}
			}
			if (record)
			{
				st.missingAfterDelivery[N - Integer.bitCount(s)]++;
			}
			int ch = strategy.restock(c, s);
			int e = ch >>> N;
			int p = ch & FULL;
			if (p != 0 && record)
			{
				st.laps++;
				st.lapBooks += Integer.bitCount(p);
				st.missingWhenLapping[N - Integer.bitCount(s)]++;
			}
			cost += trips.trip(c, e, p);
			s |= p;
			c = e;
			if (record)
			{
				st.halfTicks += cost;
			}
		}
		return st;
	}
}
