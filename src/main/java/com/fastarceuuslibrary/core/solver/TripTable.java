package com.fastarceuuslibrary.core.solver;

/**
 * {@code trip(c, e, mask)}: fastest time to leave customer {@code c}, search exactly the books in
 * {@code mask} (any order, including search time), and arrive at customer {@code e}.
 * {@code trip(c, e, 0)} is the direct walk. Built from one Held-Karp run per starting customer.
 */
public final class TripTable
{
	private static final int SIZE = HeldKarp.FULL + 1;

	private final int[][] table = new int[RouteCosts.CUSTOMERS * RouteCosts.CUSTOMERS][];

	public TripTable(RouteCosts rc)
	{
		int[][] toCustomer = new int[RouteCosts.CUSTOMERS][RouteCosts.BOOKS];
		for (int e = 0; e < RouteCosts.CUSTOMERS; e++)
		{
			for (int b = 0; b < RouteCosts.BOOKS; b++)
			{
				toCustomer[e][b] = rc.bookToCustomer[b][e];
			}
		}
		for (int c = 0; c < RouteCosts.CUSTOMERS; c++)
		{
			HeldKarp hk = new HeldKarp(rc.customerToBook[c], rc.bookToBook, rc.searchCost, HeldKarp.FULL);
			for (int e = 0; e < RouteCosts.CUSTOMERS; e++)
			{
				int[] t = new int[SIZE];
				t[0] = rc.customerToCustomer[c][e];
				for (int mask = 1; mask < SIZE; mask++)
				{
					t[mask] = hk.costThen(mask, toCustomer[e]);
				}
				table[c * RouteCosts.CUSTOMERS + e] = t;
			}
		}
	}

	public int[] row(int from, int to)
	{
		return table[from * RouteCosts.CUSTOMERS + to];
	}

	public int trip(int from, int to, int mask)
	{
		return table[from * RouteCosts.CUSTOMERS + to][mask];
	}
}
