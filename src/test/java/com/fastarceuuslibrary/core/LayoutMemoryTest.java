package com.fastarceuuslibrary.core;

import com.fastarceuuslibrary.core.LayoutMemory.Entry;
import com.fastarceuuslibrary.core.LayoutMemory.Verdict;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LayoutMemoryTest
{
	private static final long MIN = 60_000L;
	private static final long T0 = 1_000_000_000_000L;

	@Test
	public void nothingRememberedIsForgotten()
	{
		assertEquals(Verdict.FORGET, LayoutMemory.judge(null, T0));
		assertEquals(Verdict.FORGET, LayoutMemory.judge(new Entry(-1, 0, T0), T0 + MIN));
	}

	@Test
	public void withoutAShuffleTimeOnlyRecentLayoutsAreTrusted()
	{
		Entry e = new Entry(42, T0, 0);
		assertEquals(Verdict.LIKELY, LayoutMemory.judge(e, T0 + 5 * MIN));
		assertEquals(Verdict.LIKELY, LayoutMemory.judge(e, T0 + 19 * MIN));
		assertEquals(Verdict.FORGET, LayoutMemory.judge(e, T0 + 20 * MIN));
		assertEquals(Verdict.FORGET, LayoutMemory.judge(e, T0 - MIN));
	}

	@Test
	public void afterASeenShuffleTheLayoutIsCertainFor80Minutes()
	{
		Entry e = new Entry(42, T0 + 10 * MIN, T0);
		assertEquals(Verdict.CERTAIN, LayoutMemory.judge(e, T0 + 11 * MIN));
		assertEquals(Verdict.CERTAIN, LayoutMemory.judge(e, T0 + 79 * MIN));
		// 80-100 minutes in, it may have shuffled: only trusted if confirmed recently.
		assertEquals(Verdict.FORGET, LayoutMemory.judge(e, T0 + 85 * MIN));
		assertEquals(Verdict.LIKELY, LayoutMemory.judge(new Entry(42, T0 + 75 * MIN, T0), T0 + 85 * MIN));
		// Past 100 minutes the next shuffle has happened.
		assertEquals(Verdict.FORGET, LayoutMemory.judge(new Entry(42, T0 + 95 * MIN, T0), T0 + 101 * MIN));
	}

	@Test
	public void staleShuffleTimeFallsBackToUntimedRule()
	{
		// Confirmed long after the shuffle we saw, so there's been another shuffle we didn't see.
		Entry e = new Entry(42, T0 + 300 * MIN, T0);
		assertEquals(Verdict.LIKELY, LayoutMemory.judge(e, T0 + 305 * MIN));
		assertEquals(Verdict.FORGET, LayoutMemory.judge(e, T0 + 330 * MIN));
	}

	@Test
	public void confirmKeepsShuffleTimeAndShuffleVoidsLayout()
	{
		LayoutMemory m = new LayoutMemory();
		m.shuffled(330, T0);
		m.confirm(330, 7, T0 + 5 * MIN);
		assertEquals(new Entry(7, T0 + 5 * MIN, T0), m.get(330));
		assertEquals(Verdict.CERTAIN, LayoutMemory.judge(m.get(330), T0 + 60 * MIN));
		m.shuffled(330, T0 + 90 * MIN);
		assertEquals(Verdict.FORGET, LayoutMemory.judge(m.get(330), T0 + 91 * MIN));
		assertNull(m.get(301));
	}

	@Test
	public void reconfirmationsAreSavedAtMostOncePerMinute()
	{
		LayoutMemory m = new LayoutMemory();
		assertFalse(m.needsSave(T0));

		// A newly found layout is saved straight away.
		m.confirm(330, 7, T0);
		assertTrue(m.needsSave(T0));
		m.save(T0);
		assertFalse(m.hasUnsaved());

		// Finding more books in it only updates the time, which can wait a minute.
		m.confirm(330, 7, T0 + 20_000);
		assertTrue(m.hasUnsaved());
		assertFalse(m.needsSave(T0 + 20_000));
		assertFalse(m.needsSave(T0 + 59_000));
		assertTrue(m.needsSave(T0 + 60_000));
		m.save(T0 + 60_000);

		// A different layout or a shuffle doesn't wait.
		m.confirm(330, 8, T0 + 61_000);
		assertTrue(m.needsSave(T0 + 61_000));
		m.save(T0 + 61_000);
		m.shuffled(330, T0 + 62_000);
		assertTrue(m.needsSave(T0 + 62_000));
		m.save(T0 + 62_000);
		m.confirm(301, 5, T0 + 63_000);
		assertTrue(m.needsSave(T0 + 63_000));

		// Restoring from the config starts clean.
		m.restore(m.serialize());
		assertFalse(m.hasUnsaved());
	}

	@Test
	public void serializeRoundTripAndLimits()
	{
		LayoutMemory m = new LayoutMemory();
		for (int w = 301; w <= 312; w++)
		{
			m.confirm(w, w - 300, T0 + w);
		}
		LayoutMemory n = new LayoutMemory();
		n.restore(m.serialize());
		assertEquals(m.serialize(), n.serialize());
		// Only the most recent eight worlds are kept.
		assertNull(n.get(304));
		assertNotNull(n.get(305));
		assertEquals(12, n.get(312).getLayoutId());

		n.restore("garbage;301:5:10:0;302:99999:1:0;x:1:2:3;303:-1:0:7");
		assertNotNull(n.get(301));
		assertNull(n.get(302));
		assertEquals(-1, n.get(303).getLayoutId());
		n.restore(null);
		assertNull(n.get(301));
	}

	@Test
	public void trackerStartsFromRememberedLayout()
	{
		Layout truth = Layout.byId(1000);
		LayoutTracker t = new LayoutTracker();
		t.assume(truth, false);
		assertNotNull(t.solved());
		assertTrue(t.solved().sameRequestablePlacement(truth));
		assertTrue(t.isUnconfirmed());

		// An empty bookcase doesn't prove much; a book where expected does.
		int empty = 0;
		while (truth.booksAt(empty) != 0)
		{
			empty++;
		}
		t.observe(empty, null, 0);
		assertTrue(t.isUnconfirmed());
		t.observe(truth.slotOf(Book.SOUL_JOURNEY), Book.SOUL_JOURNEY, 0);
		assertFalse(t.isUnconfirmed());
		assertTrue(t.solved().sameRequestablePlacement(truth));
	}

	@Test
	public void wrongRememberedLayoutIsDroppedOnFirstContradiction()
	{
		Layout remembered = Layout.byId(1000);
		Layout actual = Layout.byId(200);
		LayoutTracker t = new LayoutTracker();
		t.assume(remembered, false);
		int slot = actual.slotOf(Book.TWILL_ACCORD);
		assertEquals(0, remembered.booksAt(slot) & Book.TWILL_ACCORD.bit());
		t.observe(slot, Book.TWILL_ACCORD, 0);
		assertFalse(t.isUnconfirmed());
		assertTrue(t.candidateCount() >= 1 && t.candidateCount() <= 5);
		assertTrue(t.solved() == null || t.solved().sameRequestablePlacement(actual));
	}
}
