package com.fastarceuuslibrary.core;

import java.util.Arrays;

/**
 * One of the 1765 possible book arrangements: a sequence index and the slot that holds the
 * sequence's first book.
 */
public final class Layout
{
	private final int sequence;
	private final int offset;
	/** Bookcase slot for each book, indexed by {@link Book#ordinal()}. */
	private final int[] slotOfBook = new int[Book.values().length];

	public Layout(int sequence, int offset)
	{
		this.sequence = sequence;
		this.offset = offset;
		Book[] seq = LibraryData.SEQUENCES[sequence];
		for (int k = 0; k < seq.length; k++)
		{
			slotOfBook[seq[k].ordinal()] = (offset + LibraryData.STEP * k) % LibraryData.SLOT_COUNT;
		}
	}

	/** Layouts are numbered {@code sequence * SLOT_COUNT + offset}. */
	public static Layout byId(int id)
	{
		return new Layout(id / LibraryData.SLOT_COUNT, id % LibraryData.SLOT_COUNT);
	}

	public int id()
	{
		return sequence * LibraryData.SLOT_COUNT + offset;
	}

	public int getSequence()
	{
		return sequence;
	}

	public int getOffset()
	{
		return offset;
	}

	public int slotOf(Book book)
	{
		return slotOfBook[book.ordinal()];
	}

	public int slotOf(int bookOrdinal)
	{
		return slotOfBook[bookOrdinal];
	}

	/**
	 * Bit mask (per {@link Book#ordinal()}) of the books in the physical bookcase containing {@code slot}.
	 * Usually zero or one book, but a duplicated bookcase can hold two.
	 */
	public int booksAt(int slot)
	{
		int phys = LibraryData.physical(slot);
		int mask = 0;
		for (int b = 0; b < slotOfBook.length; b++)
		{
			if (LibraryData.physical(slotOfBook[b]) == phys)
			{
				mask |= 1 << b;
			}
		}
		return mask;
	}

	/** True when both layouts put every requestable book in the same physical bookcase. */
	public boolean sameRequestablePlacement(Layout other)
	{
		for (int b = 0; b < Book.REQUESTABLE_COUNT; b++)
		{
			if (LibraryData.physical(slotOfBook[b]) != LibraryData.physical(other.slotOfBook[b]))
			{
				return false;
			}
		}
		return true;
	}

	@Override
	public boolean equals(Object o)
	{
		return o instanceof Layout && ((Layout) o).sequence == sequence && ((Layout) o).offset == offset;
	}

	@Override
	public int hashCode()
	{
		return id();
	}

	@Override
	public String toString()
	{
		return "Layout{seq=" + sequence + ", offset=" + offset + ", slots=" + Arrays.toString(slotOfBook) + "}";
	}
}
