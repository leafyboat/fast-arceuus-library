package com.fastarceuuslibrary.core;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LibraryDataTest
{
	@Test
	public void slotsAndStep()
	{
		assertEquals(353, LibraryData.SLOT_COUNT);
		assertEquals(22, LibraryData.STEP);
		assertEquals(1765, LibraryData.LAYOUT_COUNT);
	}

	@Test
	public void sequencesArePermutationsOfAllBooks()
	{
		for (Book[] seq : LibraryData.SEQUENCES)
		{
			assertEquals(16, seq.length);
			assertEquals(EnumSet.allOf(Book.class), EnumSet.of(seq[0], seq));
		}
	}

	@Test
	public void fiveDuplicatedPhysicalBookcases()
	{
		Set<Integer> physical = new HashSet<>();
		int duplicates = 0;
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot++)
		{
			if (LibraryData.physical(slot) != slot)
			{
				duplicates++;
			}
			physical.add(LibraryData.physical(slot));
		}
		assertEquals(5, duplicates);
		assertEquals(348, physical.size());
	}

	@Test
	public void everyLayoutPlacesEveryBook()
	{
		for (int id = 0; id < LibraryData.LAYOUT_COUNT; id++)
		{
			Layout l = Layout.byId(id);
			int all = 0;
			for (int b = 0; b < Book.values().length; b++)
			{
				all |= l.booksAt(l.slotOf(b));
			}
			assertEquals((1 << 16) - 1, all);
			assertEquals(id, l.id());
		}
	}

	@Test
	public void bookLookups()
	{
		for (Book b : Book.values())
		{
			assertEquals(b, Book.byItemId(b.getItemId()));
			assertEquals(b, Book.byDialogName(b.getDialogName()));
		}
		assertTrue(Book.RADAS_CENSUS.isRequestable());
		assertTrue(!Book.VARLAMORE_ENVOY.isRequestable());
		assertEquals(Customer.SAM, Customer.byNpcId(7049));
	}
}
