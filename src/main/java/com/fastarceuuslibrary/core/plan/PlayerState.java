package com.fastarceuuslibrary.core.plan;

import lombok.Value;

/** Snapshot of everything the planner needs about the player. */
@Value
public class PlayerState
{
	/** Nav graph node of the player's tile, or -1 if outside the library. */
	int playerNode;
	/** Requestable books held (bit per {@code Book.ordinal()}). */
	int inventory;
	/** Customer index with an active request, or -1. */
	int requestCustomer;
	/** Requested book ordinal, or -1. */
	int requestBook;
	/** Customer index helped most recently (cannot give the next request), or -1 if unknown. */
	int lastHelped;

	public boolean hasRequest()
	{
		return requestCustomer >= 0 && requestBook >= 0;
	}
}
