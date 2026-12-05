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
	public void readOnLongRunsOrForSpace()
	{
		assertEquals(Reading.NONE, InventoryAdvice.reading(0, 0, 3, true, 30, 8));
		assertEquals(Reading.ON_THE_RUN, InventoryAdvice.reading(4, 10, 3, true, 8, 8));
		assertEquals(Reading.NONE, InventoryAdvice.reading(4, 10, 3, true, 7, 8));
		assertEquals(Reading.NONE, InventoryAdvice.reading(4, 10, 3, false, 30, 8));
		assertEquals(Reading.NEED_SPACE, InventoryAdvice.reading(4, 2, 3, false, 0, 8));
		assertEquals(Reading.ON_THE_RUN, InventoryAdvice.reading(4, 3, 3, true, 20, 8));
	}
}
