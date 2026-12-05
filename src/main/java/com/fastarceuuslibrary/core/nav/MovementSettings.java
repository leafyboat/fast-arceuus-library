package com.fastarceuuslibrary.core.nav;

import com.fastarceuuslibrary.core.Timing;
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
	/** Ticks spent on a one-floor railing jump-down; each further floor adds {@link Timing#RAILING_PER_EXTRA_FLOOR}. */
	int railingTicks;
	/** Agility level, used to decide which railing jumps are available. */
	int agilityLevel;

	public static MovementSettings defaults()
	{
		return new MovementSettings(true, Timing.STAIRS, Timing.RAILING, 99);
	}

	public int stepCost()
	{
		return running ? 1 : 2;
	}

	public int transportCost(Transport t)
	{
		if (t.getKind() == Transport.Kind.RAILING)
		{
			int extraFloors = Math.max(0, t.getOriginPlane() - t.getDestPlane() - 1);
			return 2 * (railingTicks + Timing.RAILING_PER_EXTRA_FLOOR * extraFloors);
		}
		return 2 * stairTicks;
	}

	public boolean canUse(Transport t)
	{
		return agilityLevel >= t.getAgilityLevel();
	}
}
