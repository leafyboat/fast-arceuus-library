package com.fastarceuuslibrary.core.solver;

import lombok.Getter;

/**
 * Solved values for one layout. {@link com.fastarceuuslibrary.core.plan.Planner} works out
 * decisions from arbitrary positions on top of these values.
 */
public final class Solution
{
	private static final int N = RouteCosts.BOOKS;
	private static final int FULL = HeldKarp.FULL;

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

	Solution(double[][] h, double[][] restock, int[][] restockChoice, double lower, double upper)
	{
		this.h = h;
		this.restock = restock;
		this.restockChoice = restockChoice;
		this.gain = (lower + upper) / 2;
		this.gainLowerBound = lower;
		this.gainUpperBound = upper;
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
