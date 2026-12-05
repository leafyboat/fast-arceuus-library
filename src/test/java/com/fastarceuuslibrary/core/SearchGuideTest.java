package com.fastarceuuslibrary.core;

import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.nav.NavGraph;
import java.util.Arrays;
import java.util.BitSet;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class SearchGuideTest
{
	private static final int SEARCH = 4;

	private static int[] unsearched()
	{
		int[] s = new int[LibraryData.SLOT_COUNT];
		Arrays.fill(s, LayoutTracker.UNSEARCHED);
		return s;
	}

	@Test
	public void atTheStartEveryBookcaseIsWorthAboutTheSame()
	{
		BitSet all = new LayoutTracker().candidates();
		SearchGuide.Forecast f = SearchGuide.forecast(all);
		assertEquals(LibraryData.LAYOUT_COUNT, f.getCandidates());
		for (int p = 0; p < LibraryData.SLOT_COUNT; p++)
		{
			if (LibraryData.physical(p) == p)
			{
				// 15 of the 16 books are requestable, in each of 5 sequences: 75 layouts per bookcase (150 for the duplicated ones).
				assertTrue("slot " + p, f.getHits()[p] >= 70 && f.getHits()[p] <= 150);
				assertTrue(f.getBits()[p] > 0.4 && f.getBits()[p] < 0.8);
			}
		}
	}

	@Test
	public void withEqualInformationTheNearerBookcaseWins()
	{
		BitSet all = new LayoutTracker().candidates();
		int[] travel = new int[LibraryData.SLOT_COUNT];
		Arrays.fill(travel, 40);
		travel[100] = 2;
		assertEquals(100, SearchGuide.next(all, unsearched(), travel, SEARCH).getSlot());
	}

	@Test
	public void searchedBookcasesAreNeverSuggestedAgain()
	{
		Layout truth = Layout.byId(777);
		LayoutTracker t = new LayoutTracker();
		int[] travel = new int[LibraryData.SLOT_COUNT];
		for (int i = 0; i < 400 && t.solved() == null; i++)
		{
			int[] searched = t.searchedBookcases();
			SearchGuide.Pick pick = SearchGuide.next(t.candidates(), searched, travel, SEARCH);
			assertNotNull(pick);
			assertEquals(LayoutTracker.UNSEARCHED, searched[pick.getSlot()]);
			int placed = truth.booksAt(pick.getSlot()) & Book.ALL_REQUESTABLE;
			t.observe(pick.getSlot(), placed == 0 ? null : Book.byOrdinal(Integer.numberOfTrailingZeros(placed)));
		}
		assertNotNull(t.solved());
		assertTrue(t.solved().sameRequestablePlacement(truth));
		assertNull("nothing left to learn", SearchGuide.next(t.candidates(), t.searchedBookcases(), travel, SEARCH));
	}

	@Test
	public void followingTheGuideFindsEveryLayoutQuickly()
	{
		LibraryGraph g = LibraryGraph.create(MovementSettings.defaults());
		int start = g.customerTiles(Customer.VILLIA.ordinal())[0];
		long totalTicks = 0;
		int runs = 0;
		for (int id = 0; id < LibraryData.LAYOUT_COUNT; id += 59)
		{
			Layout truth = Layout.byId(id);
			LayoutTracker t = new LayoutTracker();
			int node = start;
			int time = 0;
			while (t.solved() == null)
			{
				int[] travel = SearchGuide.travelFrom(g, node);
				SearchGuide.Pick pick = SearchGuide.next(t.candidates(), t.searchedBookcases(), travel, SEARCH);
				assertNotNull(pick);
				time += pick.getTravel() + SEARCH;
				node = g.slotTiles(pick.getSlot())[0];
				int placed = truth.booksAt(pick.getSlot()) & Book.ALL_REQUESTABLE;
				t.observe(pick.getSlot(), placed == 0 ? null : Book.byOrdinal(Integer.numberOfTrailingZeros(placed)));
				assertTrue("layout " + id + " took too long", time < 2 * 400);
			}
			assertTrue(t.solved().sameRequestablePlacement(truth));
			totalTicks += time / 2;
			runs++;
		}
		// The simulator (SearchGuideCompare) averages ~59 ticks from a mix of starting points.
		assertTrue("average " + totalTicks / runs + " ticks", totalTicks / runs < 90);
	}

	@Test
	public void travelFromMatchesDistanceFields()
	{
		LibraryGraph g = LibraryGraph.create(MovementSettings.defaults());
		int from = g.customerTiles(Customer.SAM.ordinal())[0];
		int[] travel = SearchGuide.travelFrom(g, from);
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot += 7)
		{
			assertEquals("slot " + slot, g.fieldToSlot(slot).distance(from), travel[slot]);
			assertNotEquals(NavGraph.INF, travel[slot]);
		}
	}
}
