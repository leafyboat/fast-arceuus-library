package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.InventoryAdvice;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/**
 * Outlines the reward books to read and the potion to drink, when the plugin says it's time. The
 * outline follows the item's own sprite (like Inventory Tags), so it lines up with the item and
 * doesn't tint it.
 */
class InventoryAdviceOverlay extends WidgetItemOverlay
{
	private final FastArceuusLibraryPlugin plugin;
	private final FastArceuusLibraryConfig config;
	private final ItemManager itemManager;

	@Inject
	InventoryAdviceOverlay(FastArceuusLibraryPlugin plugin, FastArceuusLibraryConfig config, ItemManager itemManager)
	{
		this.plugin = plugin;
		this.config = config;
		this.itemManager = itemManager;
		showOnInventory();
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		if (!plugin.isInLibrary())
		{
			return;
		}
		boolean read = itemId == InventoryAdvice.REWARD_BOOK && plugin.getReading() != InventoryAdvice.Reading.NONE;
		// The item's widget index is its inventory slot.
		boolean drink = item.getWidget() != null && item.getWidget().getIndex() == plugin.getPotionSlot();
		if (!read && !drink)
		{
			return;
		}
		BufferedImage outline = itemManager.getItemOutline(itemId, item.getQuantity(), config.inventoryHighlightColor());
		Rectangle r = item.getCanvasBounds();
		g.drawImage(outline, r.x, r.y, null);
	}
}
