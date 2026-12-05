package com.fastarceuuslibrary.core.solver;

import java.util.Arrays;

/**
 * Exact shortest paths through every subset of books (Held-Karp dynamic programming).
 * <p>
 * {@code dp[mask][j]} is the cheapest time to start at a fixed origin, search every book in
 * {@code mask} exactly once in any order, and finish having just searched book {@code j}. With 15
 * books that is 2^15 x 15 states and about 7M transitions, which takes milliseconds.
 */
public final class HeldKarp
{
	static final int N = RouteCosts.BOOKS;
	static final int FULL = (1 << N) - 1;
	private static final int INF = Integer.MAX_VALUE / 4;

	private final int[] dp;
	private final int[][] bookToBook;
	private final int searchCost;

	/**
	 * @param startToBook time from the origin to each book (INF = unreachable or excluded)
	 * @param allowed     only subsets of this mask are computed
	 */
	public HeldKarp(int[] startToBook, int[][] bookToBook, int searchCost, int allowed)
	{
		this.bookToBook = bookToBook;
		this.searchCost = searchCost;
		this.dp = new int[(FULL + 1) * N];
		Arrays.fill(dp, INF);

		for (int j = 0; j < N; j++)
		{
			if ((allowed & (1 << j)) != 0)
			{
				dp[(1 << j) * N + j] = startToBook[j] + searchCost;
			}
		}
		for (int mask = 1; mask <= FULL; mask++)
		{
			if ((mask & ~allowed) != 0)
			{
				continue;
			}
			int base = mask * N;
			for (int j = 0; j < N; j++)
			{
				int cur = dp[base + j];
				if (cur >= INF)
				{
					continue;
				}
				int[] row = bookToBook[j];
				int rest = allowed & ~mask;
				while (rest != 0)
				{
					int k = Integer.numberOfTrailingZeros(rest);
					rest &= rest - 1;
					int nm = mask | (1 << k);
					int v = cur + row[k] + searchCost;
					int idx = nm * N + k;
					if (v < dp[idx])
					{
						dp[idx] = v;
					}
				}
			}
		}
	}

	/** Cheapest time to search every book in {@code mask} and then reach a target with the given costs. */
	public int costThen(int mask, int[] bookToTarget)
	{
		int last = bestLast(mask, bookToTarget);
		return last < 0 ? INF : dp[mask * N + last] + bookToTarget[last];
	}

	/** Visiting order (book ordinals) achieving {@link #costThen}. */
	public int[] orderThen(int mask, int[] bookToTarget)
	{
		return order(mask, bestLast(mask, bookToTarget));
	}

	/** The last book of the cheapest order through {@code mask} to the target, or -1 if none is reachable. */
	private int bestLast(int mask, int[] bookToTarget)
	{
		if (mask == 0)
		{
			throw new IllegalArgumentException("empty mask");
		}
		int best = INF;
		int last = -1;
		int base = mask * N;
		int m = mask;
		while (m != 0)
		{
			int j = Integer.numberOfTrailingZeros(m);
			m &= m - 1;
			int v = dp[base + j] + bookToTarget[j];
			if (v < best)
			{
				best = v;
				last = j;
			}
		}
		return last;
	}

	/** Visiting order (book ordinals) that searches {@code mask} and ends at {@code last}. */
	private int[] order(int mask, int last)
	{
		int[] order = new int[Integer.bitCount(mask)];
		int pos = order.length - 1;
		int cur = last;
		int m = mask;
		while (true)
		{
			order[pos--] = cur;
			int prevMask = m & ~(1 << cur);
			if (prevMask == 0)
			{
				break;
			}
			int target = dp[m * N + cur] - searchCost;
			int found = -1;
			int pm = prevMask;
			while (pm != 0)
			{
				int i = Integer.numberOfTrailingZeros(pm);
				pm &= pm - 1;
				if (dp[prevMask * N + i] + bookToBook[i][cur] == target)
				{
					found = i;
					break;
				}
			}
			if (found < 0)
			{
				throw new IllegalStateException("Held-Karp backtrack failed");
			}
			m = prevMask;
			cur = found;
		}
		return order;
	}
}
