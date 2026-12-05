package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.plan.Plan;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** Marks the route's stops on the minimap. */
class RouteMinimapOverlay extends Overlay
{
	private final Client client;
	private final FastArceuusLibraryPlugin plugin;
	private final FastArceuusLibraryConfig config;

	@Inject
	RouteMinimapOverlay(Client client, FastArceuusLibraryPlugin plugin, FastArceuusLibraryConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		if (!plugin.isInLibrary() || !config.showMinimap())
		{
			return null;
		}
		WorldView wv = client.getTopLevelWorldView();
		int plane = wv.getPlane();
		Plan plan = plugin.getRouteService().getSnapshot().getPlan();
		List<Plan.Stop> stops = plan.getStops();
		int last = config.showFullRoute() ? stops.size() - 1 : Math.min(0, stops.size() - 1);
		for (int i = last; i >= 0; i--)
		{
			if (stops.get(i).getType() == Plan.StopType.EXPLORE && !config.guideSearch())
			{
				continue;
			}
			mark(g, wv, plane, stops.get(i), i == 0 ? config.nextColor() : config.routeColor());
		}
		return null;
	}

	private void mark(Graphics2D g, WorldView wv, int plane, Plan.Stop stop, Color color)
	{
		int x;
		int y;
		int p;
		if (stop.isBookcase())
		{
			x = LibraryData.x(stop.getSlot());
			y = LibraryData.y(stop.getSlot());
			p = LibraryData.plane(stop.getSlot());
		}
		else
		{
			Customer c = stop.getCustomer();
			x = c.getSpawnX();
			y = c.getSpawnY();
			p = 0;
		}
		if (p != plane)
		{
			return;
		}
		LocalPoint lp = LocalPoint.fromWorld(wv, x, y);
		if (lp == null)
		{
			return;
		}
		Point mini = Perspective.localToMinimap(client, lp);
		if (mini != null)
		{
			OverlayUtil.renderMinimapLocation(g, mini, color);
		}
	}
}
