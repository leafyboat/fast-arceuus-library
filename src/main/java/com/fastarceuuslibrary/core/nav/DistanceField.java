package com.fastarceuuslibrary.core.nav;

import java.util.Arrays;

/** Result of a backwards search: time from every tile to a target set, and the next tile to take. */
public final class DistanceField
{
	private final int[] dist;
	private final int[] next;

	DistanceField(int[] dist, int[] next)
	{
		this.dist = dist;
		this.next = next;
	}

	/** Half-ticks from {@code node} to the nearest target, in whole ticks, or {@link NavGraph#INF}. */
	public int distance(int node)
	{
		return NavGraph.wholeTicks(dist[node]);
	}

	/** Next tile from {@code node} toward the target, or -1 at a target or when unreachable. */
	public int next(int node)
	{
		return next[node];
	}

	/** Shortest time from any of {@code nodes} to the target. */
	public int distanceFrom(int[] nodes)
	{
		int best = NavGraph.INF;
		for (int n : nodes)
		{
			best = Math.min(best, dist[n]);
		}
		return NavGraph.wholeTicks(best);
	}

	/** Tiles from {@code start} to the target, following next-pointers; empty if unreachable. */
	public int[] trace(int start)
	{
		if (start < 0 || distance(start) >= NavGraph.INF)
		{
			return new int[0];
		}
		int[] buf = new int[64];
		int n = 0;
		int cur = start;
		while (cur >= 0 && n < 4096)
		{
			if (n == buf.length)
			{
				buf = Arrays.copyOf(buf, n * 2);
			}
			buf[n++] = cur;
			cur = next[cur];
		}
		return Arrays.copyOf(buf, n);
	}

	/** The tile in {@code nodes} closest to the target. */
	public int closest(int[] nodes)
	{
		int best = NavGraph.INF;
		int arg = -1;
		for (int n : nodes)
		{
			if (dist[n] < best)
			{
				best = dist[n];
				arg = n;
			}
		}
		return arg;
	}
}
