package com.fastarceuuslibrary.core.plan;

import lombok.AllArgsConstructor;
import lombok.Value;

/** Snapshot of everything the planner needs about the player. */
@Value
@AllArgsConstructor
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
	/**
	 * Customers (bit per index) who may have given a request we haven't seen yet; 0 when the request
	 * state is known. While non-zero the planner can't route and asks the player to check.
	 */
	int unknownRequestFrom;
	/** Node each customer stands on, by index, -1 if not in view; null when none are known. */
	int[] customerNodes;
	/** The request came in this conversation while its book was held, so the game hands it over here. */
	boolean handInNow;

	public PlayerState(int playerNode, int inventory, int requestCustomer, int requestBook, int lastHelped, int unknownRequestFrom)
	{
		this(playerNode, inventory, requestCustomer, requestBook, lastHelped, unknownRequestFrom, null, false);
	}

	public boolean isRequestKnown()
	{
		return unknownRequestFrom == 0;
	}

	public boolean hasRequest()
	{
		return isRequestKnown() && requestCustomer >= 0 && requestBook >= 0;
	}
}
