package com.fastarceuuslibrary.core.solver;

import lombok.Getter;

/**
 * Solved values for one layout. Lookups are O(1). Decisions from arbitrary positions are worked out
 * by {@link Planner} on top of these values.
 */
public final class Solution
{
	static final int N = RouteCosts.BOOKS;
	static final int FULL = HeldKarp.FULL;

	@Getter
	private final RouteCosts costs;
	@Getter
	private final TripTable trips;
	private final double[][] h;
	private final double[][] restock;
	private final int[][] restockChoice;
	/** Optimal average half-ticks per book, excluding dialogue. */
	@Getter
	private final double gain;
	@Getter
	private final double gainLowerBound;
	@Getter
	private final double gainUpperBound;
	@Getter
	private final int improvementSweeps;
	@Getter
	private final int evaluationSweeps;
	@Getter
	private final long solveMillis;

	Solution(RouteCosts costs, TripTable trips, double[][] h, double[][] restock, int[][] restockChoice,
		double gain, double lower, double upper, int improvementSweeps, int evaluationSweeps, long solveMillis)
	{
		this.costs = costs;
		this.trips = trips;
		this.h = h;
		this.restock = restock;
		this.restockChoice = restockChoice;
		this.gain = gain;
		this.gainLowerBound = lower;
		this.gainUpperBound = upper;
		this.improvementSweeps = improvementSweeps;
		this.evaluationSweeps = evaluationSweeps;
		this.solveMillis = solveMillis;
	}

	/** Relative value (half-ticks) of asking customer {@code c} for a request while holding {@code inventory}. */
	public double value(int c, int inventory)
	{
		return h[c][inventory & FULL];
	}

	/** Relative value of having just delivered to {@code c}, holding {@code inventory}. */
	public double restockValue(int c, int inventory)
	{
		return restock[c][inventory & FULL];
	}

	/** Best next customer after delivering to {@code c}. */
	public int restockCustomer(int c, int inventory)
	{
		return restockChoice[c][inventory & FULL] >>> N;
	}

	/** Books worth collecting between delivering to {@code c} and asking the next customer. */
	public int restockBooks(int c, int inventory)
	{
		return restockChoice[c][inventory & FULL] & FULL;
	}

	/** Best set of books (including the request) for a trip that starts and ends at {@code c}. */
	public int forcedTrip(int c, int inventory, int request)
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
			double v = tcc[q | rb] + restock[c][s | q];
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

	/** Average ticks per book, including a fixed dialogue overhead. */
	public double ticksPerBook(double dialogueTicks)
	{
		return gain / 2.0 + dialogueTicks;
	}

	public double booksPerHour(double dialogueTicks)
	{
		return 6000.0 / ticksPerBook(dialogueTicks);
	}
}
