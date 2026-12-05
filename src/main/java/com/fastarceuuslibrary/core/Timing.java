package com.fastarceuuslibrary.core;

/**
 * How long the library's actions take with tick-perfect play, measured in game (see
 * docs/research/game-mechanics.md, "Action timings"). Each is the time lost compared with running on:
 * from reaching the tile you act from to the tick before your next step, if you click the moment the
 * result shows. These are the plugin's defaults; the books/hour it shows is a ceiling built on them.
 */
public final class Timing
{
	/** Searching a bookcase: the result shows 3 ticks after you reach it. */
	public static final int SEARCH = 3;
	/** Stairs: you're on the new floor 2 ticks after reaching them. */
	public static final int STAIRS = 2;
	/** A one-floor railing jump: onto the railing, over it, and down. */
	public static final int RAILING = 6;
	/** Each further floor a railing jump drops adds this. */
	public static final int RAILING_PER_EXTRA_FLOOR = 2;
	/**
	 * Talking, per book delivered. Each dialogue line costs a tick, and every book takes three: the
	 * request, your answer, and the thanks (in one visit if you already hold the book, two otherwise).
	 */
	public static final int DIALOGUE_PER_BOOK = 3;

	private Timing()
	{
	}
}
