package com.fastarceuuslibrary.core;

import java.util.Random;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LayoutTrackerTest
{
	private static final Book[] REQUESTABLE = java.util.Arrays.copyOf(Book.values(), Book.REQUESTABLE_COUNT);

	@Test
	public void oneFoundBookLeavesAtMostFiveCandidates()
	{
		Layout truth = Layout.byId(1234);
		LayoutTracker t = new LayoutTracker();
		t.observe(truth.slotOf(Book.TWILL_ACCORD), Book.TWILL_ACCORD, 0);
		assertTrue(t.candidateCount() <= 5);
		assertTrue(t.candidateCount() >= 1);
	}

	@Test
	public void convergesFromRandomSearches()
	{
		Random rng = new Random(1);
		for (int trial = 0; trial < 50; trial++)
		{
			Layout truth = Layout.byId(rng.nextInt(LibraryData.LAYOUT_COUNT));
			LayoutTracker t = new LayoutTracker();
			int searches = 0;
			while (t.solved() == null && searches < 400)
			{
				int slot = rng.nextInt(LibraryData.SLOT_COUNT);
				int books = truth.booksAt(slot);
				Book found = books == 0 ? null : Book.byOrdinal(Integer.numberOfTrailingZeros(books));
				t.observe(slot, found, 0);
				searches++;
			}
			Layout solved = t.solved();
			assertNotNull(solved);
			assertTrue(solved.sameRequestablePlacement(truth));
		}
	}

	@Test
	public void emptySearchIsExplainedByCarriedBook()
	{
		Layout truth = Layout.byId(42);
		LayoutTracker t = new LayoutTracker();
		int slot = truth.slotOf(Book.SOUL_JOURNEY);
		// An empty result while carrying the book must not rule out the true layout.
		t.observe(slot, null, Book.SOUL_JOURNEY.bit());
		t.observe(truth.slotOf(Book.RADAS_CENSUS), Book.RADAS_CENSUS, 0);
		t.observe(truth.slotOf(Book.HOSIDIUS_LETTER), Book.HOSIDIUS_LETTER, 0);
		assertNotNull(t.solved());
		assertTrue(t.solved().sameRequestablePlacement(truth));
	}

	@Test
	public void contradictionRestartsTracking()
	{
		Layout before = Layout.byId(100);
		Layout after = Layout.byId(1600);
		LayoutTracker t = new LayoutTracker();
		observeUntilSolved(t, before);
		assertTrue(t.solved().sameRequestablePlacement(before));
		// Books shuffle without us seeing the message; the next search contradicts the old layout.
		Book moved = null;
		for (Book b : REQUESTABLE)
		{
			if ((before.booksAt(after.slotOf(b)) & b.bit()) == 0)
			{
				moved = b;
				break;
			}
		}
		assertNotNull(moved);
		t.observe(after.slotOf(moved), moved, 0);
		assertTrue(t.candidateCount() >= 1 && t.candidateCount() <= 5);
		observeUntilSolved(t, after);
		assertTrue(t.solved().sameRequestablePlacement(after));
	}

	private static void observeUntilSolved(LayoutTracker t, Layout truth)
	{
		for (Book b : REQUESTABLE)
		{
			if (t.solved() != null && t.solved().sameRequestablePlacement(truth))
			{
				return;
			}
			t.observe(truth.slotOf(b), b, 0);
		}
		assertNotNull(t.solved());
	}

	@Test
	public void recordsSearchedBookcases()
	{
		Layout truth = Layout.byId(777);
		LayoutTracker t = new LayoutTracker();
		int found = truth.slotOf(Book.TWILL_ACCORD);
		int empty = -1;
		for (int slot = 0; slot < LibraryData.SLOT_COUNT && empty < 0; slot++)
		{
			if (truth.booksAt(slot) == 0)
			{
				empty = slot;
			}
		}
		int versionBefore = t.getVersion();
		t.observe(empty, null, 0);
		t.observe(found, Book.TWILL_ACCORD, 0);
		assertTrue(t.getVersion() > versionBefore);
		int[] searched = t.searchedBookcases();
		assertEquals(LayoutTracker.EMPTY, searched[LibraryData.physical(empty)]);
		assertEquals(Book.TWILL_ACCORD.ordinal(), searched[LibraryData.physical(found)]);
		int unsearched = 0;
		for (int r : searched)
		{
			unsearched += r == LayoutTracker.UNSEARCHED ? 1 : 0;
		}
		assertEquals(LibraryData.SLOT_COUNT - 2, unsearched);

		// Searching the same empty bookcase again still refreshes listeners.
		int v = t.getVersion();
		t.observe(empty, null, 0);
		assertTrue(t.getVersion() > v);

		t.reset();
		assertEquals(LayoutTracker.UNSEARCHED, t.searchedBookcases()[LibraryData.physical(found)]);
	}

	@Test
	public void resetForgetsEverything()
	{
		LayoutTracker t = new LayoutTracker();
		Layout truth = Layout.byId(5);
		t.observe(truth.slotOf(Book.RADAS_CENSUS), Book.RADAS_CENSUS, 0);
		t.reset();
		assertEquals(LibraryData.LAYOUT_COUNT, t.candidateCount());
		assertNull(t.solved());
	}
}
