package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.InventoryAdvice;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Stroke;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/** Boxes the reward books to read and the potion to drink, when the plugin says it's time. */
class InventoryAdviceOverlay extends WidgetItemOverlay
{
	private static final Stroke STROKE = new BasicStroke(2f);

	private final FastArceuusLibraryPlugin plugin;
	private final FastArceuusLibraryConfig config;

	@Inject
	InventoryAdviceOverlay(FastArceuusLibraryPlugin plugin, FastArceuusLibraryConfig config)
	{
		this.plugin = plugin;
		this.config = config;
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
		Rectangle r = item.getCanvasBounds();
		Color c = config.inventoryHighlightColor();
		Stroke old = g.getStroke();
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha() / 5));
		g.fill(r);
		g.setColor(c);
		g.setStroke(STROKE);
		g.drawRect(r.x + 1, r.y + 1, r.width - 2, r.height - 2);
		g.setStroke(old);
	}
}
