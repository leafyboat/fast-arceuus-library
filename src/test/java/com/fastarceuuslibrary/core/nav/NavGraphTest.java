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
}
