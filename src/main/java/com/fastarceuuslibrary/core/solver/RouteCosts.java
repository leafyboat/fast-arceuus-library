package com.fastarceuuslibrary.core.solver;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.nav.LibraryGraph;

/**
 * Travel times (half-ticks) between the 15 requestable books and the 3 customers for one layout,
 * plus the per-bookcase search time. This is everything the solver needs to know about geometry.
 */
public final class RouteCosts
{
	public static final int BOOKS = Book.REQUESTABLE_COUNT;
	public static final int CUSTOMERS = Customer.COUNT;

	/** [from book][to book] */
	final int[][] bookToBook = new int[BOOKS][BOOKS];
	/** [customer][book] */
	final int[][] customerToBook = new int[CUSTOMERS][BOOKS];
	/** [book][customer] */
	final int[][] bookToCustomer = new int[BOOKS][CUSTOMERS];
	/** [customer][customer] */
	final int[][] customerToCustomer = new int[CUSTOMERS][CUSTOMERS];
	/** Half-ticks spent searching one bookcase. */
	final int searchCost;

	RouteCosts(int searchCost)
	{
		this.searchCost = searchCost;
	}

	public static RouteCosts build(LibraryGraph graph, Layout layout, int searchTicks)
	{
		RouteCosts rc = new RouteCosts(2 * searchTicks);
		for (int a = 0; a < BOOKS; a++)
		{
			int[] fromTiles = graph.slotTiles(layout.slotOf(a));
			for (int b = 0; b < BOOKS; b++)
			{
				rc.bookToBook[a][b] = a == b ? 0 : graph.fieldToSlot(layout.slotOf(b)).distanceFrom(fromTiles);
			}
			for (int c = 0; c < CUSTOMERS; c++)
			{
				rc.bookToCustomer[a][c] = graph.fieldToCustomer(c).distanceFrom(fromTiles);
			}
		}
		for (int c = 0; c < CUSTOMERS; c++)
		{
			int[] fromTiles = graph.customerTiles(c);
			for (int b = 0; b < BOOKS; b++)
			{
				rc.customerToBook[c][b] = graph.fieldToSlot(layout.slotOf(b)).distanceFrom(fromTiles);
			}
			for (int e = 0; e < CUSTOMERS; e++)
			{
				rc.customerToCustomer[c][e] = c == e ? 0 : graph.fieldToCustomer(e).distanceFrom(fromTiles);
			}
		}
		return rc;
	}

	public int getSearchCost()
	{
		return searchCost;
	}

	public int customerToCustomer(int c, int e)
	{
		return customerToCustomer[c][e];
	}

	/** The book-to-book matrix itself (do not modify). */
	public int[][] bookToBookMatrix()
	{
		return bookToBook;
	}

	/** Travel time from customer {@code c} to every book (copy). */
	public int[] fromCustomer(int c)
	{
		return customerToBook[c].clone();
	}

	/** Travel time from every book to customer {@code e} (copy). */
	public int[] toCustomer(int e)
	{
		int[] col = new int[BOOKS];
		for (int b = 0; b < BOOKS; b++)
		{
			col[b] = bookToCustomer[b][e];
		}
		return col;
	}
}
