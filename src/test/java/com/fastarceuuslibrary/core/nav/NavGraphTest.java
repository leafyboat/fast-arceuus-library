package com.fastarceuuslibrary.core.nav;

import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.LibraryData;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class NavGraphTest
{
	private static final int GRACKLEBONE = Customer.GRACKLEBONE.ordinal();

	@Test
	public void everyBookcaseHasOneSearchTileAndIsReachable()
	{
		LibraryGraph g = LibraryGraph.create(new MovementSettings(true, 2, 3, 1));
		DistanceField toCustomer = g.fieldToCustomer(GRACKLEBONE);
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot++)
		{
			assertEquals("slot " + slot, 1, g.slotTiles(slot).length);
			assertTrue("slot " + slot + " unreachable", toCustomer.distanceFrom(g.slotTiles(slot)) < NavGraph.INF);
			assertTrue(g.fieldToSlot(slot).distanceFrom(g.customerTiles(GRACKLEBONE)) < NavGraph.INF);
		}
	}

	@Test
	public void middleRingIsOnlyReachableThroughTopFloor()
	{
		LibraryGraph g = LibraryGraph.create(new MovementSettings(true, 2, 3, 1));
		NavGraph nav = g.getNav();
		// Slot 170 is on the middle-floor central ring (1625, 3813, 1).
		int ringSlot = 170;
		assertEquals(1, LibraryData.plane(ringSlot));
		DistanceField toRing = g.fieldToSlot(ringSlot);
		int[] path = traceFrom(toRing, g.customerTiles(GRACKLEBONE)[0]);
		boolean visitedTop = false;
		for (int node : path)
		{
			visitedTop |= nav.plane(node) == 2;
		}
		assertTrue("path to the middle ring must pass through the top floor", visitedTop);
	}

	@Test
	public void railingsShortenTheWayDown()
	{
		LibraryGraph slow = LibraryGraph.create(new MovementSettings(true, 2, 3, 1));
		LibraryGraph fast = LibraryGraph.create(new MovementSettings(true, 2, 3, 99));
		int ringSlot = 170;
		int down = fast.fieldToCustomer(GRACKLEBONE).distanceFrom(fast.slotTiles(ringSlot));
		int downSlow = slow.fieldToCustomer(GRACKLEBONE).distanceFrom(slow.slotTiles(ringSlot));
		assertTrue(down < downSlow / 2);
		// Going up is unaffected: railings are one-way.
		assertEquals(slow.fieldToSlot(ringSlot).distanceFrom(slow.customerTiles(GRACKLEBONE)),
			fast.fieldToSlot(ringSlot).distanceFrom(fast.customerTiles(GRACKLEBONE)));
	}

	@Test
	public void walkingCostsTwiceRunning()
	{
		LibraryGraph run = LibraryGraph.create(new MovementSettings(true, 2, 3, 1));
		LibraryGraph walk = LibraryGraph.create(new MovementSettings(false, 2, 3, 1));
		// Ground-floor slot 0: no stairs involved, so the cost doubles exactly.
		int a = run.fieldToSlot(0).distanceFrom(run.customerTiles(GRACKLEBONE));
		int b = walk.fieldToSlot(0).distanceFrom(walk.customerTiles(GRACKLEBONE));
		assertEquals(2 * a, b);
	}

	@Test
	public void gamePathMatchesTheGamesSearchOrderInOpenSpace()
	{
		LibraryGraph g = LibraryGraph.create(new MovementSettings(true, 2, 3, 99));
		NavGraph nav = g.getNav();
		int center = findOpenArea(nav, 3);
		assertTrue("need an open 7x7 area", center >= 0);
		int cx = nav.x(center);
		int cy = nav.y(center);
		int p = nav.plane(center);
		for (int dx = -3; dx <= 3; dx++)
		{
			for (int dy = -3; dy <= 3; dy++)
			{
				int[] path = nav.gamePath(center, new int[]{nav.node(cx + dx, cy + dy, p)});
				int[][] expected = openFieldPath(dx, dy);
				assertEquals("to " + dx + "," + dy, expected.length, path.length);
				for (int i = 0; i < path.length; i++)
				{
					assertEquals(cx + expected[i][0], nav.x(path[i]));
					assertEquals(cy + expected[i][1], nav.y(path[i]));
				}
			}
		}
	}

	@Test
	public void walkedPathsStayShortestAndKeepTransports()
	{
		LibraryGraph g = LibraryGraph.create(new MovementSettings(true, 2, 3, 99));
		NavGraph nav = g.getNav();
		int[] from = g.customerTiles(GRACKLEBONE);
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot += 7)
		{
			DistanceField f = g.fieldToSlot(slot);
			int start = from[0];
			int[] raw = traceFrom(f, start);
			int[] walked = nav.asWalked(raw, g.slotTiles(slot));
			assertEquals("slot " + slot, raw.length, walked.length);
			assertEquals(raw[0], walked[0]);
			assertEquals(raw[raw.length - 1], walked[walked.length - 1]);
			int hopsRaw = 0;
			int hopsWalked = 0;
			for (int i = 1; i < raw.length; i++)
			{
				hopsRaw += nav.isTransportEdge(raw[i - 1], raw[i]) ? 1 : 0;
				hopsWalked += nav.isTransportEdge(walked[i - 1], walked[i]) ? 1 : 0;
				// Every non-transport step is a single tile in some direction.
				if (!nav.isTransportEdge(walked[i - 1], walked[i]))
				{
					assertTrue(Math.max(Math.abs(nav.x(walked[i]) - nav.x(walked[i - 1])),
						Math.abs(nav.y(walked[i]) - nav.y(walked[i - 1]))) == 1);
				}
			}
			assertEquals(hopsRaw, hopsWalked);
		}
	}

	/** Breadth-first search on an obstacle-free grid, trying W, E, S, N, SW, SE, NW, NE in that order. */
	private static int[][] openFieldPath(int tx, int ty)
	{
		int[][] order = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
		int r = 8;
		int w = 2 * r + 1;
		int[] parent = new int[w * w];
		java.util.Arrays.fill(parent, -2);
		java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
		int s = r * w + r;
		parent[s] = -1;
		q.add(s);
		int target = (ty + r) * w + (tx + r);
		while (!q.isEmpty())
		{
			int cur = q.poll();
			if (cur == target)
			{
				break;
			}
			int x = cur % w;
			int y = cur / w;
			for (int[] d : order)
			{
				int nx = x + d[0];
				int ny = y + d[1];
				if (nx < 0 || ny < 0 || nx >= w || ny >= w || parent[ny * w + nx] != -2)
				{
					continue;
				}
				parent[ny * w + nx] = cur;
				q.add(ny * w + nx);
			}
		}
		java.util.List<int[]> out = new java.util.ArrayList<>();
		for (int v = target; v >= 0; v = parent[v])
		{
			out.add(0, new int[]{v % w - r, v / w - r});
		}
		return out.toArray(new int[0][]);
	}

	/** A tile whose surroundings (Chebyshev radius {@code rad} + 1) allow movement in every direction. */
	private static int findOpenArea(NavGraph nav, int rad)
	{
		CollisionGrid grid = nav.getGrid();
		for (int p = 0; p < 3; p++)
		{
			for (int y = grid.getBaseY() + rad + 1; y < grid.getBaseY() + 63 - rad; y++)
			{
				for (int x = grid.getBaseX() + rad + 1; x < grid.getBaseX() + 63 - rad; x++)
				{
					boolean open = true;
					for (int dx = -rad - 1; dx <= rad + 1 && open; dx++)
					{
						for (int dy = -rad - 1; dy <= rad + 1 && open; dy++)
						{
							int xx = x + dx;
							int yy = y + dy;
							open = grid.n(xx, yy, p) && grid.s(xx, yy, p) && grid.e(xx, yy, p) && grid.w(xx, yy, p)
								&& grid.ne(xx, yy, p) && grid.nw(xx, yy, p) && grid.se(xx, yy, p) && grid.sw(xx, yy, p);
						}
					}
					if (open)
					{
						return nav.node(x, y, p);
					}
				}
			}
		}
		return -1;
	}

	private static int[] traceFrom(DistanceField f, int start)
	{
		int[] buf = new int[4096];
		int n = 0;
		for (int cur = start; cur >= 0 && n < buf.length; cur = f.next(cur))
		{
			buf[n++] = cur;
		}
		return java.util.Arrays.copyOf(buf, n);
	}

	@Test
	public void forwardDistancesMatchBackwardOnes()
	{
		LibraryGraph g = LibraryGraph.create(MovementSettings.defaults());
		NavGraph nav = g.getNav();
		// Includes one-way railing jumps, so going up and coming down differ.
		int ring = g.slotTiles(170)[0];
		int customer = g.customerTiles(GRACKLEBONE)[0];
		int[] fromRing = nav.distancesFrom(ring);
		int[] fromCustomer = nav.distancesFrom(customer);
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot += 5)
		{
			DistanceField to = g.fieldToSlot(slot);
			assertEquals(to.distance(ring), fromRing[g.slotTiles(slot)[0]]);
			assertEquals(to.distance(customer), fromCustomer[g.slotTiles(slot)[0]]);
		}
		assertTrue("railing down is quicker than walking up", fromRing[customer] < fromCustomer[ring]);
	}
}
