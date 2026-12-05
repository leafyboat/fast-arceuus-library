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

	/**
	 * Keeps the suggested potion highlighted until it's drunk. Without this the highlight blinks as
	 * run energy hovers around the threshold: it drains while running and regenerates while searching.
	 */
	public static final class PotionLatch
	{
		/** Energy regained (units) that releases the latch even if the highlighted item wasn't touched. */
		static final int RELEASE_GAIN = 1000;

		private int slot = -1;
		private int item;
		private int energyAtLatch;

		/** The slot to highlight now, or -1. Same arguments as {@link #potionToDrink}. */
		public int update(int[] items, int energy, boolean staminaActive, int thresholdPercent)
		{
			if (slot >= 0)
			{
				boolean untouched = slot < items.length && items[slot] == item;
				// A dose from another slot, or a long rest, also counts as having had a drink.
				if (untouched && energy < energyAtLatch + RELEASE_GAIN)
				{
					return slot;
				}
				slot = -1;
			}
			int pick = potionToDrink(items, energy, staminaActive, thresholdPercent);
			if (pick >= 0)
			{
				slot = pick;
				item = items[pick];
				energyAtLatch = energy;
			}
			return pick;
		}

		public void reset()
		{
			slot = -1;
		}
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
		/** Out fetching books: read them while running between bookcases, it costs no time. */
		ON_TRIP,
		/** Not enough free slots for the books still to collect: read some now. */
		NEED_SPACE
	}

	/**
	 * Whether to read reward books now. Reading takes about two ticks per book and doesn't stop you
	 * running, so the free time is a trip out to the bookcases. Short hops between customers aren't
	 * worth it. The trip starts when the route has a bookcase to search and ends at the next customer,
	 * so the highlight stays on for the whole trip instead of blinking with each leg.
	 *
	 * @param rewardBooks    Books of Arcane Knowledge held
	 * @param freeSlots      empty inventory slots
	 * @param booksToCollect books the current route still picks up
	 * @param onTrip         the player is out fetching books (see above)
	 */
	public static Reading reading(int rewardBooks, int freeSlots, int booksToCollect, boolean onTrip)
	{
		if (rewardBooks <= 0)
		{
			return Reading.NONE;
		}
		if (freeSlots < booksToCollect)
		{
			return Reading.NEED_SPACE;
		}
		return onTrip ? Reading.ON_TRIP : Reading.NONE;
	}
}
