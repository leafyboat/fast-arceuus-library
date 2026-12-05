package com.fastarceuuslibrary.core;

import com.fastarceuuslibrary.core.InventoryAdvice.Potion;
import com.fastarceuuslibrary.core.InventoryAdvice.Reading;
import java.util.Arrays;
import net.runelite.api.gameval.ItemID;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class InventoryAdviceTest
{
	private static int[] inv(int... ids)
	{
		int[] items = new int[28];
		Arrays.fill(items, -1);
		System.arraycopy(ids, 0, items, 0, ids.length);
		return items;
	}

	@Test
	public void recognisesPotionsAndMixes()
	{
		assertEquals(Potion.STAMINA, InventoryAdvice.potionOf(ItemID._4DOSESTAMINA));
		assertEquals(4, InventoryAdvice.dosesOf(ItemID._4DOSESTAMINA));
		assertEquals(Potion.SUPER_ENERGY, InventoryAdvice.potionOf(ItemID.BRUTAL_2DOSE2ENERGY));
		assertEquals(2, InventoryAdvice.dosesOf(ItemID.BRUTAL_2DOSE2ENERGY));
		assertEquals(Potion.ENERGY, InventoryAdvice.potionOf(ItemID._1DOSE1ENERGY));
		assertEquals(null, InventoryAdvice.potionOf(InventoryAdvice.REWARD_BOOK));
	}

	@Test
	public void nothingToDrinkAboveTheThreshold()
	{
		int[] items = inv(ItemID._4DOSE2ENERGY);
		assertEquals(-1, InventoryAdvice.potionToDrink(items, 3000, false, 30));
		assertEquals(0, InventoryAdvice.potionToDrink(items, 2999, false, 30));
		assertEquals(-1, InventoryAdvice.potionToDrink(inv(InventoryAdvice.REWARD_BOOK), 0, false, 30));
	}

	@Test
	public void staminaFirstUnlessItsEffectIsRunning()
	{
		int[] items = inv(ItemID._4DOSE2ENERGY, ItemID._3DOSESTAMINA, ItemID._2DOSE1ENERGY);
		assertEquals(1, InventoryAdvice.potionToDrink(items, 1000, false, 30));
		assertEquals(0, InventoryAdvice.potionToDrink(items, 1000, true, 30));
		// Only stamina left while it's running: still worth it for the restore.
		assertEquals(0, InventoryAdvice.potionToDrink(inv(ItemID._3DOSESTAMINA), 1000, true, 30));
	}

	@Test
	public void fewestDosesFirst()
	{
		int[] items = inv(ItemID._4DOSE2ENERGY, ItemID._1DOSE2ENERGY, ItemID.BRUTAL_2DOSE2ENERGY);
		assertEquals(1, InventoryAdvice.potionToDrink(items, 500, false, 30));
	}

	@Test
	public void avoidsOverflowingWhenTheThresholdIsHigh()
	{
		// At 82%, a 20% restore would overflow but a 15% one fits.
		int[] items = inv(ItemID._4DOSE2ENERGY, ItemID._4DOSE1ENERGY);
		assertEquals(1, InventoryAdvice.potionToDrink(items, 8200, true, 90));
		// Nothing fits: drink the best anyway.
		assertEquals(0, InventoryAdvice.potionToDrink(inv(ItemID._4DOSE2ENERGY), 8900, true, 90));
	}

	@Test
	public void readOnFetchTripsOrForSpace()
	{
		assertEquals(Reading.NONE, InventoryAdvice.reading(0, 0, 3, true));
		assertEquals(Reading.ON_TRIP, InventoryAdvice.reading(4, 10, 3, true));
		assertEquals(Reading.NONE, InventoryAdvice.reading(4, 10, 3, false));
		assertEquals(Reading.NEED_SPACE, InventoryAdvice.reading(4, 2, 3, false));
		assertEquals(Reading.ON_TRIP, InventoryAdvice.reading(4, 3, 3, true));
	}

	@Test
	public void potionStaysHighlightedUntilDrunk()
	{
		InventoryAdvice.PotionLatch latch = new InventoryAdvice.PotionLatch();
		int[] items = inv(ItemID._4DOSE2ENERGY, ItemID._2DOSE2ENERGY);
		assertEquals(-1, latch.update(items, 3100, false, 30));
		assertEquals(1, latch.update(items, 2950, false, 30));
		// Regenerating back over the threshold while searching doesn't switch it off.
		assertEquals(1, latch.update(items, 3050, false, 30));
		assertEquals(1, latch.update(items, 2990, false, 30));
		// Drinking from it changes the item: released, and nothing more needed.
		items[1] = ItemID._1DOSE2ENERGY;
		assertEquals(-1, latch.update(items, 4950, false, 30));
		// Still low after a dose: highlighted again, the fewest doses first.
		assertEquals(1, latch.update(items, 2000, false, 30));
		// Drinking from another slot instead also releases it.
		items[0] = ItemID._3DOSE2ENERGY;
		assertEquals(-1, latch.update(items, 4000, false, 30));
		// Moving the potion to another slot re-picks.
		assertEquals(1, latch.update(items, 2500, false, 30));
		int[] moved = inv(ItemID._1DOSE2ENERGY, ItemID._3DOSE2ENERGY);
		assertEquals(0, latch.update(moved, 2500, false, 30));
	}
}
