package com.fastarceuuslibrary.core;

import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.ItemID;

/**
 * When to read reward books and which energy potion to drink. Pure decisions; the plugin supplies
 * the inventory, run energy and route, and highlights what this returns.
 */
public final class InventoryAdvice
{
	/** Book of Arcane Knowledge, given for every delivered book. Not stackable. */
	public static final int REWARD_BOOK = ItemID.ARCEUUS_LIBRARY_REWARD;
	public static final int INVENTORY_SIZE = 28;

	private InventoryAdvice()
	{
	}

	/** Run energy restorers, best first when the stamina effect isn't running (OSRS Wiki, Energy). */
	@Getter
	@RequiredArgsConstructor
	public enum Potion
	{
		/** 20% per dose and 70% less drain for 2 minutes. */
		STAMINA(20),
		SUPER_ENERGY(20),
		/** 15% per dose since 19 Aug 2026 (was 10%). */
		ENERGY(15);

		/** Run energy restored per dose, in percent. */
		private final int restorePercent;
	}

	private static final Map<Integer, int[]> POTIONS = new HashMap<>();

	static
	{
		potion(Potion.STAMINA, ItemID._1DOSESTAMINA, ItemID._2DOSESTAMINA, ItemID._3DOSESTAMINA, ItemID._4DOSESTAMINA);
		potion(Potion.STAMINA, ItemID.BRUTAL_1DOSESTAMINA, ItemID.BRUTAL_2DOSESTAMINA);
		potion(Potion.SUPER_ENERGY, ItemID._1DOSE2ENERGY, ItemID._2DOSE2ENERGY, ItemID._3DOSE2ENERGY, ItemID._4DOSE2ENERGY);
		potion(Potion.SUPER_ENERGY, ItemID.BRUTAL_1DOSE2ENERGY, ItemID.BRUTAL_2DOSE2ENERGY);
		potion(Potion.ENERGY, ItemID._1DOSE1ENERGY, ItemID._2DOSE1ENERGY, ItemID._3DOSE1ENERGY, ItemID._4DOSE1ENERGY);
		potion(Potion.ENERGY, ItemID.BRUTAL_1DOSE1ENERGY, ItemID.BRUTAL_2DOSE1ENERGY);
	}

	/** Registers item ids for 1, 2, ... doses. */
	private static void potion(Potion kind, int... byDoses)
	{
		for (int i = 0; i < byDoses.length; i++)
		{
			POTIONS.put(byDoses[i], new int[]{kind.ordinal(), i + 1});
		}
	}

	/** The potion an item is, or null. */
	public static Potion potionOf(int itemId)
	{
		int[] p = POTIONS.get(itemId);
		return p == null ? null : Potion.values()[p[0]];
	}

	/** Doses left in a potion item, or 0. */
	public static int dosesOf(int itemId)
	{
		int[] p = POTIONS.get(itemId);
		return p == null ? 0 : p[1];
	}

	/**
	 * The inventory slot to drink from now, or -1.
	 * <p>
	 * Nothing until run energy drops below the threshold: drinking later wastes nothing (as long as you
	 * never run out), and standing around at full energy wastes the natural regeneration. Then:
	 * <ol>
	 * <li>a stamina potion if its effect isn't running, since the reduced drain is worth more than any
	 * restore;</li>
	 * <li>otherwise the biggest restore that doesn't overflow 100%: super energy, then energy, then a
	 * stamina potion (which would only reset the effect's timer);</li>
	 * <li>of that kind, the item with the fewest doses, to free an inventory slot sooner.</li>
	 * </ol>
	 *
	 * @param items            item id in each inventory slot (-1 or 0 for empty)
	 * @param energy           run energy, 0-10000
	 * @param staminaActive    whether a stamina potion's effect is running
	 * @param thresholdPercent drink when energy is below this
	 */
	public static int potionToDrink(int[] items, int energy, boolean staminaActive, int thresholdPercent)
	{
		if (energy >= thresholdPercent * 100)
		{
			return -1;
		}
		Potion[] order = staminaActive
			? new Potion[]{Potion.SUPER_ENERGY, Potion.ENERGY, Potion.STAMINA}
			: new Potion[]{Potion.STAMINA, Potion.SUPER_ENERGY, Potion.ENERGY};
		int fallback = -1;
		for (Potion kind : order)
		{
			int slot = fewestDoses(items, kind);
			if (slot < 0)
			{
				continue;
			}
			boolean fits = energy + kind.restorePercent * 100 <= 10_000;
			if (fits || (kind == Potion.STAMINA && !staminaActive))
			{
				return slot;
			}
			if (fallback < 0)
			{
				fallback = slot;
			}
		}
		return fallback;
	}

	private static int fewestDoses(int[] items, Potion kind)
	{
		int best = -1;
		for (int i = 0; i < items.length; i++)
		{
			if (potionOf(items[i]) == kind && (best < 0 || dosesOf(items[i]) < dosesOf(items[best])))
			{
				best = i;
			}
		}
		return best;
	}

	public enum Reading
	{
		/** Keep the reward books for later. */
		NONE,
		/** Running a long way: read them on the way, it costs no time. */
		ON_THE_RUN,
		/** Not enough free slots for the books still to collect: read some now. */
		NEED_SPACE
	}

	/**
	 * Whether to read reward books now. Reading takes about two ticks per book and doesn't stop you
	 * running, so the free time is a long run: click where you're going, then read on the way.
	 *
	 * @param rewardBooks    Books of Arcane Knowledge held
	 * @param freeSlots      empty inventory slots
	 * @param booksToCollect books the current route still picks up
	 * @param moving         the player is on the move
	 * @param tilesLeft      running distance to the next stop (half-ticks, i.e. tiles at a run)
	 * @param minTiles       only suggest reading on the run with at least this far to go
	 */
	public static Reading reading(int rewardBooks, int freeSlots, int booksToCollect, boolean moving, int tilesLeft, int minTiles)
	{
		if (rewardBooks <= 0)
		{
			return Reading.NONE;
		}
		if (freeSlots < booksToCollect)
		{
			return Reading.NEED_SPACE;
		}
		return moving && tilesLeft >= minTiles ? Reading.ON_THE_RUN : Reading.NONE;
	}
}
