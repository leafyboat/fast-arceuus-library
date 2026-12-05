package com.fastarceuuslibrary.core.plan;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import java.util.Collections;
import java.util.List;
import lombok.Getter;
import lombok.Value;

/** What to do next: an ordered list of stops, split into the current leg and a predicted follow-up. */
@Getter
public final class Plan
{
	public enum StopType
	{
		/** Search the bookcase holding this book. */
		SEARCH,
		/** Hand the requested book to this customer. */
		DELIVER,
		/** Ask this customer for a new request. */
		ASK,
		/** Search this bookcase to learn the layout (no particular book expected). */
		EXPLORE
	}

	@Value
	public static class Stop
	{
		StopType type;
		/** Book to search for (SEARCH), or the book being delivered (DELIVER); null for ASK. */
		Book book;
		/** Bookcase slot for SEARCH, else -1. */
		int slot;
		/** Customer for DELIVER and ASK, else null. */
		Customer customer;
		/** Search tiles (bookcase) or standing tiles (customer), as nav graph nodes. */
		int[] targetNodes;

		/** True for stops at a bookcase ({@link #getSlot()} is valid), false for customers. */
		public boolean isBookcase()
		{
			return type == StopType.SEARCH || type == StopType.EXPLORE;
		}

		/** A bookcase to search while the layout is unknown. */
		public static Stop explore(int slot, int[] targetNodes)
		{
			return new Stop(StopType.EXPLORE, null, slot, null, targetNodes);
		}
	}

	public enum Reason
	{
		/** The layout isn't known yet. */
		NO_LAYOUT,
		/** Requested book is held: deliver it. */
		DELIVER_HELD,
		/** Requested book is missing: fetch it (plus extras) and deliver. */
		FETCH,
		/** No request: go and ask the next customer, possibly restocking first. */
		NEXT_CUSTOMER,
		/** A request may exist that we haven't seen: talk to a customer to find out. No route. */
		UNKNOWN_REQUEST
	}

	private final Reason reason;
	/** Stops for the current leg, in order. */
	private final List<Stop> stops;
	/** Predicted stops after the current leg finishes (the restock decision after delivering). */
	private final List<Stop> followUp;
	/** Estimated time for the current leg, in half-ticks. */
	private final int legHalfTicks;
	/** True when computed from the exact solution, false when using the fallback heuristic. */
	private final boolean optimal;

	public Plan(Reason reason, List<Stop> stops, List<Stop> followUp, int legHalfTicks, boolean optimal)
	{
		this.reason = reason;
		this.stops = Collections.unmodifiableList(stops);
		this.followUp = Collections.unmodifiableList(followUp);
		this.legHalfTicks = legHalfTicks;
		this.optimal = optimal;
	}

	public static Plan none()
	{
		return new Plan(Reason.NO_LAYOUT, Collections.emptyList(), Collections.emptyList(), 0, false);
	}

	/** While the layout is unknown: search this bookcase next. */
	public static Plan explore(Stop stop, int halfTicks)
	{
		return new Plan(Reason.NO_LAYOUT, Collections.singletonList(stop), Collections.emptyList(), halfTicks, false);
	}

	public int extraBooks()
	{
		int n = 0;
		for (Stop s : stops)
		{
			if (s.getType() == StopType.SEARCH)
			{
				n++;
			}
		}
		return reason == Reason.FETCH ? Math.max(0, n - 1) : n;
	}
}
