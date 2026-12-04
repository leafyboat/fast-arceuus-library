package com.fastarceuuslibrary.core;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Narrows down the current library layout from bookcase search results.
 * <p>
 * Keeps the set of all {@link LibraryData#LAYOUT_COUNT} layouts that agree with every search made since
 * the last reshuffle. When no candidate agrees with the observations any more, the books must have moved,
 * so the tracker restarts from the newest observation alone.
 */
public final class LayoutTracker
{
	/** A search result: the physical bookcase searched, and the book found (null if nothing). */
	private static final class Observation
	{
		final int physicalSlot;
		final Book book;
		/** Books the player was carrying, which might explain an empty search. */
		final int carriedMask;

		Observation(int physicalSlot, Book book, int carriedMask)
		{
			this.physicalSlot = physicalSlot;
			this.book = book;
			this.carriedMask = carriedMask;
		}
	}

	private static final Layout[] ALL = new Layout[LibraryData.LAYOUT_COUNT];

	static
	{
		for (int i = 0; i < ALL.length; i++)
		{
			ALL[i] = Layout.byId(i);
		}
	}

	private final BitSet candidates = new BitSet(LibraryData.LAYOUT_COUNT);
	private final List<Observation> observations = new ArrayList<>();
	private int version;
	/** True while the candidates come from a remembered layout no search has confirmed yet. */
	private boolean unconfirmed;

	public LayoutTracker()
	{
		reset();
	}

	public synchronized void reset()
	{
		candidates.set(0, LibraryData.LAYOUT_COUNT);
		observations.clear();
		unconfirmed = false;
		version++;
	}

	/**
	 * Start from a layout remembered from earlier (see {@link LayoutMemory}) instead of from scratch.
	 * Every layout with the same requestable-book placement stays a candidate. The next search either
	 * confirms it or, if it contradicts it, makes tracking start over from that search.
	 *
	 * @param confirmed true if the layout is known to be current, false if it's only likely
	 */
	public synchronized void assume(Layout layout, boolean confirmed)
	{
		candidates.clear();
		for (int id = 0; id < ALL.length; id++)
		{
			if (ALL[id].sameRequestablePlacement(layout))
			{
				candidates.set(id);
			}
		}
		observations.clear();
		unconfirmed = !confirmed;
		version++;
	}

	/** True while tracking a remembered layout that no search has confirmed yet. */
	public synchronized boolean isUnconfirmed()
	{
		return unconfirmed;
	}

	/**
	 * Record a search.
	 *
	 * @param slot        any slot index of the bookcase searched
	 * @param book        the book found, or null for "You don't find anything useful here."
	 * @param carriedMask books the player was carrying at the time (bit per {@link Book#ordinal()})
	 * @return true if the set of candidate layouts changed
	 */
	public synchronized boolean observe(int slot, Book book, int carriedMask)
	{
		Observation obs = new Observation(LibraryData.physical(slot), book, carriedMask);
		BitSet before = (BitSet) candidates.clone();
		applyObservation(obs);
		if (!candidates.isEmpty() && book != null)
		{
			// A book where the remembered layout says it should be: it's current.
			unconfirmed = false;
		}
		if (candidates.isEmpty())
		{
			unconfirmed = false;
			// The library reshuffled since the earlier observations; only the new one still holds.
			observations.clear();
			candidates.set(0, LibraryData.LAYOUT_COUNT);
			applyObservation(obs);
			if (candidates.isEmpty())
			{
				// Contradicts every layout on its own; ignore it.
				candidates.set(0, LibraryData.LAYOUT_COUNT);
				version++;
				return true;
			}
		}
		observations.add(obs);
		// Bump even if the candidates didn't change, so "searched" markers refresh.
		version++;
		return !before.equals(candidates);
	}

	private void applyObservation(Observation obs)
	{
		for (int id = candidates.nextSetBit(0); id >= 0; id = candidates.nextSetBit(id + 1))
		{
			if (!consistent(ALL[id], obs))
			{
				candidates.clear(id);
			}
		}
	}

	private static boolean consistent(Layout layout, Observation obs)
	{
		int placed = layout.booksAt(obs.physicalSlot);
		if (obs.book != null)
		{
			return (placed & obs.book.bit()) != 0;
		}
		// Empty result: the layout must have nothing here, unless what it has here can come up
		// empty anyway (Varlamore Envoy outside its quest, or a book the player already carries).
		return (placed & ~(Book.VARLAMORE_ENVOY.bit() | obs.carriedMask)) == 0;
	}

	public synchronized int candidateCount()
	{
		return candidates.cardinality();
	}

	/** Monotonic counter that changes whenever the candidate set changes. */
	public synchronized int getVersion()
	{
		return version;
	}

	/**
	 * The layout, if every remaining candidate puts every requestable book in the same bookcase
	 * (candidates may still differ on Varlamore Envoy). Otherwise null.
	 */
	public synchronized Layout solved()
	{
		int first = candidates.nextSetBit(0);
		if (first < 0)
		{
			return null;
		}
		Layout layout = ALL[first];
		for (int id = candidates.nextSetBit(first + 1); id >= 0; id = candidates.nextSetBit(id + 1))
		{
			if (!layout.sameRequestablePlacement(ALL[id]))
			{
				return null;
			}
		}
		return layout;
	}

	/**
	 * For each physical bookcase slot, how many remaining candidate layouts put a requestable book there.
	 * Useful for suggesting which bookcase to search next.
	 */
	public synchronized int[] bookcaseHitCounts()
	{
		int[] counts = new int[LibraryData.SLOT_COUNT];
		for (int id = candidates.nextSetBit(0); id >= 0; id = candidates.nextSetBit(id + 1))
		{
			Layout l = ALL[id];
			for (int b = 0; b < Book.REQUESTABLE_COUNT; b++)
			{
				counts[LibraryData.physical(l.slotOf(b))]++;
			}
		}
		return counts;
	}

	/** {@link #searchedBookcases()} value for a bookcase not searched since the books last moved. */
	public static final int UNSEARCHED = -2;
	/** {@link #searchedBookcases()} value for a search that found nothing. */
	public static final int EMPTY = -1;

	/**
	 * For each physical bookcase slot: the ordinal of the book found there, {@link #EMPTY}, or
	 * {@link #UNSEARCHED}. Covers searches since the books last moved (searches from before a
	 * detected reshuffle are dropped).
	 */
	public synchronized int[] searchedBookcases()
	{
		int[] result = new int[LibraryData.SLOT_COUNT];
		java.util.Arrays.fill(result, UNSEARCHED);
		for (Observation o : observations)
		{
			result[o.physicalSlot] = o.book == null ? EMPTY : o.book.ordinal();
		}
		return result;
	}

	/**
	 * Books (bit mask) that every remaining candidate places in this bookcase, or -1 when the
	 * candidates disagree.
	 */
	public synchronized int knownBooksAt(int slot)
	{
		int found = -1;
		for (int id = candidates.nextSetBit(0); id >= 0; id = candidates.nextSetBit(id + 1))
		{
			int b = ALL[id].booksAt(slot);
			if (found == -1)
			{
				found = b;
			}
			else if (b != found)
			{
				return -1;
			}
		}
		return found;
	}
}
