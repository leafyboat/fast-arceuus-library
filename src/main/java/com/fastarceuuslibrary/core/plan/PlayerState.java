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
	/**
	 * Customers (bit per index) who may have given a request we haven't seen yet; 0 when the request
	 * state is known. While non-zero the planner can't route and asks the player to check.
	 */
	int unknownRequestFrom;

	public PlayerState(int playerNode, int inventory, int requestCustomer, int requestBook, int lastHelped, int unknownRequestFrom)
	{
		this.playerNode = playerNode;
		this.inventory = inventory;
		this.requestCustomer = requestCustomer;
		this.requestBook = requestBook;
		this.lastHelped = lastHelped;
		this.unknownRequestFrom = unknownRequestFrom;
	}

	/** State with a known request (or known absence of one). */
	public PlayerState(int playerNode, int inventory, int requestCustomer, int requestBook, int lastHelped)
	{
		this(playerNode, inventory, requestCustomer, requestBook, lastHelped, 0);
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
