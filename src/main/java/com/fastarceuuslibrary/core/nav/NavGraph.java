package com.fastarceuuslibrary.core.nav;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tile graph of the library region: 8-directional walking plus stairs and railing jumps.
 * <p>
 * Searches run <i>backwards</i> from a target set ({@link #distancesTo}): the result says, for every
 * tile, how long it takes to reach the nearest target and which tile to step to next. One search per
 * target therefore answers "how far is it from anywhere to here", which is what both the solver and
 * the overlay need.
 * <p>
 * The game moves the player once per tick, two tiles when running, so a run of an odd number of tiles
 * ends on a whole tick, not half way through one. Each run is therefore rounded up to whole ticks:
 * where it reaches a transport (here) and where it reaches its target ({@link DistanceField}).
 * Rounding up never reorders two times, so the search stays exact.
 */
public final class NavGraph
{
	public static final int INF = Integer.MAX_VALUE / 4;

	/** Half-ticks rounded up to a whole tick; {@link #INF} stays INF. */
	public static int wholeTicks(int halfTicks)
	{
		return halfTicks >= INF ? INF : halfTicks + (halfTicks & 1);
	}

	private static final int SIZE = CollisionGrid.SIZE;
	private static final int PLANE_NODES = SIZE * SIZE;
	public static final int NODE_COUNT = PLANE_NODES * CollisionGrid.PLANES;

	// Direction bit order: N, NE, E, SE, S, SW, W, NW
	private static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
	private static final int[] DY = {1, 1, 0, -1, -1, -1, 0, 1};

	private final CollisionGrid grid;
	private final MovementSettings settings;
	private final byte[] moves = new byte[NODE_COUNT];
	/** For each node, transports that arrive there: pairs of (origin node, cost). */
	private final int[][] inbound = new int[NODE_COUNT][];
	/** For each node, transports that leave from it: pairs of (destination node, cost). */
	private final int[][] outbound = new int[NODE_COUNT][];

	public NavGraph(CollisionGrid grid, List<Transport> transports, MovementSettings settings)
	{
		this.grid = grid;
		this.settings = settings;

		for (int plane = 0; plane < CollisionGrid.PLANES; plane++)
		{
			for (int ly = 0; ly < SIZE; ly++)
			{
				for (int lx = 0; lx < SIZE; lx++)
				{
					int x = grid.getBaseX() + lx;
					int y = grid.getBaseY() + ly;
					int mask = 0;
					if (grid.n(x, y, plane)) mask |= 1;
					if (grid.ne(x, y, plane)) mask |= 1 << 1;
					if (grid.e(x, y, plane)) mask |= 1 << 2;
					if (grid.se(x, y, plane)) mask |= 1 << 3;
					if (grid.s(x, y, plane)) mask |= 1 << 4;
					if (grid.sw(x, y, plane)) mask |= 1 << 5;
					if (grid.w(x, y, plane)) mask |= 1 << 6;
					if (grid.nw(x, y, plane)) mask |= 1 << 7;
					moves[node(x, y, plane)] = (byte) mask;
				}
			}
		}

		List<List<int[]>> in = new ArrayList<>();
		List<List<int[]>> out = new ArrayList<>();
		for (int i = 0; i < NODE_COUNT; i++)
		{
			in.add(null);
			out.add(null);
		}
		for (Transport t : transports)
		{
			if (!settings.canUse(t)
				|| !grid.contains(t.getOriginX(), t.getOriginY(), t.getOriginPlane())
				|| !grid.contains(t.getDestX(), t.getDestY(), t.getDestPlane()))
			{
				continue;
			}
			int from = node(t.getOriginX(), t.getOriginY(), t.getOriginPlane());
			int to = node(t.getDestX(), t.getDestY(), t.getDestPlane());
			int cost = settings.transportCost(t);
			if (in.get(to) == null)
			{
				in.set(to, new ArrayList<>());
			}
			in.get(to).add(new int[]{from, cost});
			if (out.get(from) == null)
			{
				out.set(from, new ArrayList<>());
			}
			out.get(from).add(new int[]{to, cost});
		}
		for (int i = 0; i < NODE_COUNT; i++)
		{
			inbound[i] = flatten(in.get(i));
			outbound[i] = flatten(out.get(i));
		}
	}

	private static int[] flatten(List<int[]> list)
	{
		if (list == null)
		{
			return null;
		}
		int[] r = new int[list.size() * 2];
		for (int i = 0; i < list.size(); i++)
		{
			r[2 * i] = list.get(i)[0];
			r[2 * i + 1] = list.get(i)[1];
		}
		return r;
	}

	public CollisionGrid getGrid()
	{
		return grid;
	}

	public MovementSettings getSettings()
	{
		return settings;
	}

	public int node(int x, int y, int plane)
	{
		return plane * PLANE_NODES + (y - grid.getBaseY()) * SIZE + (x - grid.getBaseX());
	}

	public boolean contains(int x, int y, int plane)
	{
		return grid.contains(x, y, plane);
	}

	public int x(int node)
	{
		return grid.getBaseX() + node % SIZE;
	}

	public int y(int node)
	{
		return grid.getBaseY() + (node % PLANE_NODES) / SIZE;
	}

	public int plane(int node)
	{
		return node / PLANE_NODES;
	}

	public boolean isWalkable(int node)
	{
		return moves[node] != 0;
	}

	/**
	 * Backwards Dijkstra from a set of target tiles.
	 *
	 * @return distance (half-ticks) from every tile to the nearest target, and the next tile on that route
	 */
	public DistanceField distancesTo(int[] targets)
	{
		int[] dist = new int[NODE_COUNT];
		int[] next = new int[NODE_COUNT];
		dijkstra(targets, inbound, dist, next);
		return new DistanceField(dist, next);
	}

	/**
	 * Forwards Dijkstra from one tile.
	 *
	 * @return time (half-ticks, in whole ticks) from {@code source} to every tile, or {@link #INF} where unreachable
	 */
	public int[] distancesFrom(int source)
	{
		int[] dist = new int[NODE_COUNT];
		dijkstra(new int[]{source}, outbound, dist, new int[NODE_COUNT]);
		for (int i = 0; i < NODE_COUNT; i++)
		{
			dist[i] = wholeTicks(dist[i]);
		}
		return dist;
	}

	/**
	 * Dijkstra over steps and transports. Walking is symmetric, so only the transport list decides the
	 * direction: {@link #inbound} searches backwards to the sources, {@link #outbound} forwards from them.
	 */
	private void dijkstra(int[] sources, int[][] transports, int[] dist, int[] next)
	{
		Arrays.fill(dist, INF);
		Arrays.fill(next, -1);

		IntHeap heap = new IntHeap(NODE_COUNT);
		for (int t : sources)
		{
			if (dist[t] != 0)
			{
				dist[t] = 0;
				heap.push(0, t);
			}
		}

		final int step = settings.stepCost();
		while (!heap.isEmpty())
		{
			int d = heap.peekKey();
			int v = heap.pop();
			if (d > dist[v])
			{
				continue;
			}
			int vx = v % SIZE;
			int vy = (v % PLANE_NODES) / SIZE;
			int base = v - vy * SIZE - vx;
			int mask = moves[v] & 0xFF;
			// Walking is symmetric: u can step to v exactly when v can step to u.
			for (int dir = 0; dir < 8; dir++)
			{
				if ((mask & (1 << dir)) == 0)
				{
					continue;
				}
				int ux = vx + DX[dir];
				int uy = vy + DY[dir];
				if (ux < 0 || uy < 0 || ux >= SIZE || uy >= SIZE)
				{
					continue;
				}
				int u = base + uy * SIZE + ux;
				int nd = d + step;
				if (nd < dist[u])
				{
					dist[u] = nd;
					next[u] = v;
					heap.push(nd, u);
				}
			}
			int[] tin = transports[v];
			if (tin != null)
			{
				for (int i = 0; i < tin.length; i += 2)
				{
					int u = tin[i];
					int nd = wholeTicks(d) + tin[i + 1];
					if (nd < dist[u])
					{
						dist[u] = nd;
						next[u] = v;
						heap.push(nd, u);
					}
				}
			}
		}
	}

	/** True if {@code to} is reached from {@code from} by a transport rather than a step. */
	/** Direction indices (see {@link #DX}) in the order the game's route finder tries them: W, E, S, N, SW, SE, NW, NE. */
	private static final int[] GAME_ORDER = {6, 2, 4, 0, 5, 3, 7, 1};

	/**
	 * The walking path the game itself takes from {@code start} to the nearest of {@code targets} on
	 * the same plane.
	 * <p>
	 * Diagonal and straight steps take the same time, so there are usually many equally short paths.
	 * The game's route finder is a breadth-first search that tries neighbours in a fixed order (west,
	 * east, south, north, south-west, south-east, north-west, north-east), keeps the first way it
	 * reaches each tile, and stops at the first target it takes off the queue. Doing the same here
	 * breaks ties the way the game does, so the drawn path matches where the player actually walks.
	 *
	 * @return tiles from start to the target reached, inclusive; null if none is reachable on start's plane
	 */
	public int[] gamePath(int start, int[] targets)
	{
		int plane = plane(start);
		int base = plane * PLANE_NODES;
		boolean[] isTarget = new boolean[PLANE_NODES];
		boolean any = false;
		for (int t : targets)
		{
			if (t >= 0 && plane(t) == plane)
			{
				isTarget[t - base] = true;
				any = true;
			}
		}
		if (!any)
		{
			return null;
		}
		int[] parent = new int[PLANE_NODES];
		Arrays.fill(parent, -2);
		int[] queue = new int[PLANE_NODES];
		int head = 0;
		int tail = 0;
		int s = start - base;
		parent[s] = -1;
		queue[tail++] = s;
		int found = -1;
		while (head < tail)
		{
			int cur = queue[head++];
			if (isTarget[cur])
			{
				found = cur;
				break;
			}
			int cx = cur % SIZE;
			int cy = cur / SIZE;
			int mask = moves[base + cur] & 0xFF;
			for (int dir : GAME_ORDER)
			{
				if ((mask & (1 << dir)) == 0)
				{
					continue;
				}
				int nx = cx + DX[dir];
				int ny = cy + DY[dir];
				if (nx < 0 || ny < 0 || nx >= SIZE || ny >= SIZE)
				{
					continue;
				}
				int nb = ny * SIZE + nx;
				if (parent[nb] == -2)
				{
					parent[nb] = cur;
					queue[tail++] = nb;
				}
			}
		}
		if (found < 0)
		{
			return null;
		}
		int len = 0;
		for (int v = found; v >= 0; v = parent[v])
		{
			len++;
		}
		int[] path = new int[len];
		for (int v = found, i = len - 1; v >= 0; v = parent[v], i--)
		{
			path[i] = base + v;
		}
		return path;
	}

	/**
	 * Re-draws a route as the game would walk it. The route's stairs and railing jumps are kept (they
	 * decide the travel time), but every walking stretch between them is replaced by {@link #gamePath}.
	 * The last stretch may end on any of {@code finalTargets} (for a customer, whichever adjacent tile
	 * the game reaches first).
	 *
	 * @param route        tiles from a distance-field trace, including transport hops
	 * @param finalTargets tiles the route may end on; null to keep the route's own last tile
	 */
	public int[] asWalked(int[] route, int[] finalTargets)
	{
		if (route == null || route.length < 2)
		{
			return route;
		}
		int[] out = new int[route.length * 2 + 16];
		int n = 0;
		int segStart = 0;
		for (int i = 1; i <= route.length; i++)
		{
			boolean end = i == route.length;
			if (!end && !isTransportEdge(route[i - 1], route[i]))
			{
				continue;
			}
			// Walking stretch route[segStart .. i-1]; a transport hop (or the end) follows.
			int[] targets = end && finalTargets != null ? finalTargets : new int[]{route[i - 1]};
			int[] walked = gamePath(route[segStart], targets);
			if (walked == null || walked.length > i - segStart)
			{
				walked = Arrays.copyOfRange(route, segStart, i);
			}
			if (n + walked.length > out.length)
			{
				out = Arrays.copyOf(out, (n + walked.length) * 2);
			}
			System.arraycopy(walked, 0, out, n, walked.length);
			n += walked.length;
			segStart = i;
		}
		return Arrays.copyOf(out, n);
	}

	public boolean isTransportEdge(int from, int to)
	{
		if (plane(from) != plane(to))
		{
			return true;
		}
		return Math.abs(x(from) - x(to)) > 1 || Math.abs(y(from) - y(to)) > 1;
	}

	/** Minimal binary heap of (key, value) int pairs. */
	private static final class IntHeap
	{
		private long[] data;
		private int size;

		IntHeap(int capacity)
		{
			data = new long[Math.max(16, capacity)];
		}

		boolean isEmpty()
		{
			return size == 0;
		}

		void push(int key, int value)
		{
			if (size == data.length)
			{
				data = Arrays.copyOf(data, size * 2);
			}
			long item = ((long) key << 32) | (value & 0xFFFFFFFFL);
			int i = size++;
			while (i > 0)
			{
				int p = (i - 1) >>> 1;
				if (data[p] <= item)
				{
					break;
				}
				data[i] = data[p];
				i = p;
			}
			data[i] = item;
		}

		int peekKey()
		{
			return (int) (data[0] >>> 32);
		}

		int pop()
		{
			long top = data[0];
			long last = data[--size];
			int i = 0;
			while (true)
			{
				int l = 2 * i + 1;
				if (l >= size)
				{
					break;
				}
				int r = l + 1;
				int c = (r < size && data[r] < data[l]) ? r : l;
				if (data[c] >= last)
				{
					break;
				}
				data[i] = data[c];
				i = c;
			}
			if (size > 0)
			{
				data[i] = last;
			}
			return (int) top;
		}
	}
}
