package com.fastarceuuslibrary.core.solver;

import java.util.Random;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class HeldKarpTest
{
	private static final int N = RouteCosts.BOOKS;

	@Test
	public void matchesBruteForceOnRandomSubsets()
	{
		Random rng = new Random(42);
		for (int trial = 0; trial < 20; trial++)
		{
			int[][] d = randomMetric(rng);
			int[] start = new int[N];
			int[] end = new int[N];
			for (int i = 0; i < N; i++)
			{
				start[i] = 1 + rng.nextInt(40);
				end[i] = 1 + rng.nextInt(40);
			}
			int search = rng.nextInt(5);
			HeldKarp hk = new HeldKarp(start, d, search, HeldKarp.FULL);
			for (int k = 0; k < 30; k++)
			{
				int mask = 0;
				int size = 1 + rng.nextInt(6);
				while (Integer.bitCount(mask) < size)
				{
					mask |= 1 << rng.nextInt(N);
				}
				int expected = brute(mask, d, start, end, search);
				assertEquals(expected, hk.costThen(mask, end));
				// The reconstructed order must achieve the same cost.
				int[] order = hk.orderThen(mask, end);
				assertEquals(Integer.bitCount(mask), order.length);
				assertEquals(expected, routeCost(order, d, start, end, search));
			}
		}
	}

	@Test
	public void restrictedToAllowedMask()
	{
		Random rng = new Random(7);
		int[][] d = randomMetric(rng);
		int[] start = new int[N];
		int[] end = new int[N];
		java.util.Arrays.fill(start, 5);
		java.util.Arrays.fill(end, 5);
		int allowed = 0b101010101010101;
		HeldKarp full = new HeldKarp(start, d, 2, HeldKarp.FULL);
		HeldKarp part = new HeldKarp(start, d, 2, allowed);
		for (int mask = allowed; mask != 0; mask = (mask - 1) & allowed)
		{
			assertEquals(full.costThen(mask, end), part.costThen(mask, end));
		}
	}

	static int[][] randomMetric(Random rng)
	{
		// Points on a grid with Chebyshev distance: a true metric, like tile movement.
		int[] x = new int[N];
		int[] y = new int[N];
		for (int i = 0; i < N; i++)
		{
			x[i] = rng.nextInt(50);
			y[i] = rng.nextInt(50);
		}
		int[][] d = new int[N][N];
		for (int i = 0; i < N; i++)
		{
			for (int j = 0; j < N; j++)
			{
				d[i][j] = Math.max(Math.abs(x[i] - x[j]), Math.abs(y[i] - y[j]));
			}
		}
		return d;
	}

	private static int brute(int mask, int[][] d, int[] start, int[] end, int search)
	{
		int[] items = new int[Integer.bitCount(mask)];
		int n = 0;
		for (int m = mask; m != 0; m &= m - 1)
		{
			items[n++] = Integer.numberOfTrailingZeros(m);
		}
		return permute(items, 0, d, start, end, search);
	}

	private static int permute(int[] a, int k, int[][] d, int[] start, int[] end, int search)
	{
		if (k == a.length)
		{
			return routeCost(a, d, start, end, search);
		}
		int best = Integer.MAX_VALUE;
		for (int i = k; i < a.length; i++)
		{
			swap(a, i, k);
			best = Math.min(best, permute(a, k + 1, d, start, end, search));
			swap(a, i, k);
		}
		return best;
	}

	private static int routeCost(int[] order, int[][] d, int[] start, int[] end, int search)
	{
		int cost = start[order[0]];
		for (int i = 1; i < order.length; i++)
		{
			cost += d[order[i - 1]][order[i]];
		}
		return cost + end[order[order.length - 1]] + search * order.length;
	}

	private static void swap(int[] a, int i, int j)
	{
		int t = a[i];
		a[i] = a[j];
		a[j] = t;
	}
}
