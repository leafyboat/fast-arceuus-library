package com.fastarceuuslibrary.core.nav;

import lombok.Value;

/**
 * Movement assumptions. All costs come out in <b>half-ticks</b> so that a running step (two tiles per
 * tick) is one unit and every cost stays an integer.
 */
@Value
public class MovementSettings
{
	/** Running moves two tiles per tick; walking one. */
	boolean running;
	/** Ticks spent climbing a staircase, from clicking it on the origin tile to arriving. */
	int stairTicks;
	/** Ticks spent on a railing jump-down. */
	int railingTicks;
	/** Agility level, used to decide which railing jumps are available. */
	int agilityLevel;

	public static MovementSettings defaults()
	{
		return new MovementSettings(true, 2, 3, 99);
	}

	public int stepCost()
	{
		return running ? 1 : 2;
	}

	public int transportCost(Transport t)
	{
		return 2 * (t.getKind() == Transport.Kind.RAILING ? railingTicks : stairTicks);
	}

	public boolean canUse(Transport t)
	{
		return agilityLevel >= t.getAgilityLevel();
	}
}
