package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.LayoutTracker;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.nav.NavGraph;
import com.fastarceuuslibrary.core.plan.Plan;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Stroke;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** Draws the planned route in the game world: path lines, numbered bookcases, customers. */
class RouteOverlay extends Overlay
{
	private static final int HINT_RADIUS = 24;
	private static final Stroke HINT_STROKE = new BasicStroke(2f);
	private static final Stroke PATH_STROKE = new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

	private final Client client;
	private final FastArceuusLibraryPlugin plugin;
	private final FastArceuusLibraryConfig config;

	@Inject
	RouteOverlay(Client client, FastArceuusLibraryPlugin plugin, FastArceuusLibraryConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		if (!plugin.isInLibrary())
		{
			return null;
		}
		WorldView wv = client.getTopLevelWorldView();
		int plane = wv.getPlane();
		if (!plugin.getRequests().isKnown() && plane == 0)
		{
			renderRequestCheck(g, plugin.getRequests().candidates());
		}
		RouteService.Snapshot snap = plugin.getRouteService().getSnapshot();
		Layout layout = snap.getLayout();
		if (layout == null || snap.getGraph() == null)
		{
			if (config.showSearchHints())
			{
				renderSearchHints(g, wv, plane);
			}
			if (config.guideSearch() && snap.getGraph() != null)
			{
				renderSearchGuide(g, wv, plane, snap);
			}
			return null;
		}
		NavGraph nav = snap.getGraph().getNav();
		Plan plan = snap.getPlan();

		Set<Integer> planned = new HashSet<>();
		for (Plan.Stop s : plan.getStops())
		{
			planned.add(s.getSlot());
		}
		if (config.labelAllBooks())
		{
			renderAllBooks(g, wv, plane, layout, planned);
		}

		// By default only the next stop is shown: the plan is recomputed after every search, so later
		// stops are just the current forecast. "Show full route" draws the whole trip.
		boolean full = config.showFullRoute();
		boolean followUp = full && config.showFollowUp();
		if (config.showPath())
		{
			if (followUp)
			{
				for (int[] path : snap.getFollowUpPaths())
				{
					drawPath(g, wv, nav, plane, path, config.followUpColor());
				}
			}
			if (full)
			{
				for (int[] path : snap.getLegPaths())
				{
					drawPath(g, wv, nav, plane, path, config.routeColor());
				}
			}
			drawPath(g, wv, nav, plane, plugin.getPlayerLegPath(), config.nextColor());
		}

		if (followUp)
		{
			List<Plan.Stop> follow = plan.getFollowUp();
			for (Plan.Stop s : follow)
			{
				if (!planned.contains(s.getSlot()) || s.getSlot() < 0)
				{
					drawStop(g, wv, plane, s, config.followUpColor(), "then " + label(s));
				}
			}
		}
		List<Plan.Stop> stops = plan.getStops();
		for (int i = full ? stops.size() - 1 : Math.min(0, stops.size() - 1); i >= 0; i--)
		{
			Color c = i == 0 ? config.nextColor() : config.routeColor();
			drawStop(g, wv, plane, stops.get(i), c, full ? (i + 1) + ". " + label(stops.get(i)) : label(stops.get(i)));
		}
		return null;
	}

	/** While the layout is unknown: the bookcase to search next, and the path to it. */
	private void renderSearchGuide(Graphics2D g, WorldView wv, int plane, RouteService.Snapshot snap)
	{
		List<Plan.Stop> stops = snap.getPlan().getStops();
		if (stops.isEmpty() || stops.get(0).getType() != Plan.StopType.EXPLORE)
		{
			return;
		}
		Plan.Stop stop = stops.get(0);
		if (config.showPath())
		{
			drawPath(g, wv, snap.getGraph().getNav(), plane, plugin.getPlayerLegPath(), config.nextColor());
		}
		int[] hits = plugin.getBookcaseHitCounts();
		int candidates = plugin.getTracker().candidateCount();
		String text = "Search";
		if (hits.length > stop.getSlot() && candidates > 0)
		{
			text += " (" + Math.round(100.0 * Math.min(candidates, hits[stop.getSlot()]) / candidates) + "%)";
		}
		drawStop(g, wv, plane, stop, config.nextColor(), text);
	}

	/** Highlights the customers who might be waiting on a book we haven't seen requested. */
	private void renderRequestCheck(Graphics2D g, int candidates)
	{
		String text = Integer.bitCount(candidates) == 1 ? "Check request" : "Your customer?";
		for (NPC npc : plugin.getCustomerNpcsView())
		{
			Customer c = Customer.byNpcId(npc.getId());
			if (c == null || (candidates & (1 << c.ordinal())) == 0)
			{
				continue;
			}
			Polygon poly = npc.getCanvasTilePoly();
			if (poly != null)
			{
				OverlayUtil.renderPolygon(g, poly, config.nextColor());
			}
			Point textLoc = npc.getCanvasTextLocation(g, text, npc.getLogicalHeight() + 40);
			if (textLoc != null)
			{
				OverlayUtil.renderTextLocation(g, textLoc, text, config.nextColor());
			}
		}
	}

	private static String label(Plan.Stop s)
	{
		switch (s.getType())
		{
			case SEARCH:
				return s.getBook().getShortName();
			case DELIVER:
				return "Deliver " + s.getBook().getShortName();
			case EXPLORE:
				return "Search";
			default:
				return "Ask " + s.getCustomer().getDisplayName();
		}
	}

	private void drawStop(Graphics2D g, WorldView wv, int plane, Plan.Stop stop, Color color, String text)
	{
		if (stop.isBookcase())
		{
			int slot = stop.getSlot();
			if (LibraryData.plane(slot) != plane)
			{
				return;
			}
			LocalPoint lp = LocalPoint.fromWorld(wv, LibraryData.x(slot), LibraryData.y(slot));
			if (lp == null)
			{
				return;
			}
			Polygon poly = Perspective.getCanvasTilePoly(client, lp);
			if (poly != null)
			{
				OverlayUtil.renderPolygon(g, poly, color);
			}
			Point textLoc = Perspective.getCanvasTextLocation(client, g, lp, text, 120);
			if (textLoc != null)
			{
				OverlayUtil.renderTextLocation(g, textLoc, text, color);
			}
			return;
		}

		if (plane != 0)
		{
			return;
		}
		for (NPC npc : plugin.getCustomerNpcsView())
		{
			if (npc.getId() == stop.getCustomer().getNpcId())
			{
				Polygon poly = npc.getCanvasTilePoly();
				if (poly != null)
				{
					OverlayUtil.renderPolygon(g, poly, color);
				}
				Point textLoc = npc.getCanvasTextLocation(g, text, npc.getLogicalHeight() + 40);
				if (textLoc != null)
				{
					OverlayUtil.renderTextLocation(g, textLoc, text, color);
				}
				return;
			}
		}
	}

	private void drawPath(Graphics2D g, WorldView wv, NavGraph nav, int plane, int[] path, Color color)
	{
		if (path == null || path.length < 2)
		{
			return;
		}
		Stroke old = g.getStroke();
		g.setStroke(PATH_STROKE);
		g.setColor(color);
		Point prev = null;
		int prevNode = -1;
		for (int node : path)
		{
			Point p = null;
			if (nav.plane(node) == plane)
			{
				LocalPoint lp = LocalPoint.fromWorld(wv, nav.x(node), nav.y(node));
				if (lp != null)
				{
					p = Perspective.localToCanvas(client, lp, plane);
				}
			}
			if (prevNode >= 0 && nav.isTransportEdge(prevNode, node))
			{
				if (prev != null)
				{
					String text = nav.plane(node) > nav.plane(prevNode) ? "Stairs up"
						: nav.plane(prevNode) - nav.plane(node) == 1 && isStairs(nav, prevNode) ? "Stairs down" : "Jump down";
					OverlayUtil.renderTextLocation(g, new Point(prev.getX() - 20, prev.getY() - 12), text, color);
					g.setStroke(PATH_STROKE);
					g.setColor(color);
				}
				prev = p;
				prevNode = node;
				continue;
			}
			if (prev != null && p != null)
			{
				g.drawLine(prev.getX(), prev.getY(), p.getX(), p.getY());
			}
			prev = p;
			prevNode = node;
		}
		g.setStroke(old);
	}

	/** Railing jumps start on the inner edge of the central ring; everything else is a staircase. */
	private static boolean isStairs(NavGraph nav, int node)
	{
		int x = nav.x(node);
		int y = nav.y(node);
		boolean ring = x >= 1626 && x <= 1639 && y >= 3801 && y <= 3814;
		boolean centralStairs = (x == 1638 || x == 1639) && (y == 3803 || y == 3810);
		return !ring || centralStairs;
	}

	private void renderSearchHints(Graphics2D g, WorldView wv, int plane)
	{
		int[] hits = plugin.getBookcaseHitCounts();
		int[] searched = plugin.getSearchedBookcases();
		int candidates = plugin.getTracker().candidateCount();
		Player player = client.getLocalPlayer();
		if (hits.length == 0 || searched.length == 0 || candidates == 0 || player == null)
		{
			return;
		}
		WorldPoint me = player.getWorldLocation();

		// Brightness is relative to the most likely bookcase in view: at the start every bookcase has
		// the same small chance, and absolute shading would make them all nearly invisible.
		int maxHits = 0;
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot++)
		{
			if (inHintRange(slot, plane, me) && searched[slot] == LayoutTracker.UNSEARCHED)
			{
				maxHits = Math.max(maxHits, hits[slot]);
			}
		}

		Color hint = config.hintColor();
		Color done = config.searchedColor();
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot++)
		{
			if (!inHintRange(slot, plane, me))
			{
				continue;
			}
			LocalPoint lp = LocalPoint.fromWorld(wv, LibraryData.x(slot), LibraryData.y(slot));
			Polygon poly = lp == null ? null : Perspective.getCanvasTilePoly(client, lp);
			if (poly == null)
			{
				continue;
			}

			int result = searched[slot];
			if (result != LayoutTracker.UNSEARCHED)
			{
				String text = result == LayoutTracker.EMPTY ? "empty" : Book.byOrdinal(result).getShortName();
				OverlayUtil.renderPolygon(g, poly, done, withAlpha(done, 50), HINT_STROKE);
				drawLabel(g, lp, text, done);
				continue;
			}
			if (hits[slot] == 0 || maxHits == 0)
			{
				continue;
			}
			double rel = (double) hits[slot] / maxHits;
			Color c = withAlpha(hint, (int) (hint.getAlpha() * (0.35 + 0.65 * rel)));
			OverlayUtil.renderPolygon(g, poly, c, withAlpha(hint, (int) (60 * rel)), HINT_STROKE);
			double p = Math.min(1.0, (double) hits[slot] / candidates);
			if (p >= 0.2)
			{
				drawLabel(g, lp, Math.round(p * 100) + "%", c);
			}
		}
	}

	private static boolean inHintRange(int slot, int plane, WorldPoint me)
	{
		return LibraryData.physical(slot) == slot && LibraryData.plane(slot) == plane
			&& Math.abs(LibraryData.x(slot) - me.getX()) <= HINT_RADIUS
			&& Math.abs(LibraryData.y(slot) - me.getY()) <= HINT_RADIUS;
	}

	private void drawLabel(Graphics2D g, LocalPoint lp, String text, Color color)
	{
		Point textLoc = Perspective.getCanvasTextLocation(client, g, lp, text, 80);
		if (textLoc != null)
		{
			OverlayUtil.renderTextLocation(g, textLoc, text, withAlpha(color, 255));
		}
	}

	private static Color withAlpha(Color c, int alpha)
	{
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha)));
	}

	private void renderAllBooks(Graphics2D g, WorldView wv, int plane, Layout layout, Set<Integer> planned)
	{
		for (int b = 0; b < Book.REQUESTABLE_COUNT; b++)
		{
			int slot = layout.slotOf(b);
			if (LibraryData.plane(slot) != plane || planned.contains(slot))
			{
				continue;
			}
			LocalPoint lp = LocalPoint.fromWorld(wv, LibraryData.x(slot), LibraryData.y(slot));
			if (lp == null)
			{
				continue;
			}
			Book book = Book.byOrdinal(b);
			boolean held = (plugin.getInventoryMask() & book.bit()) != 0;
			Color c = held ? Color.GRAY : Color.WHITE;
			Point textLoc = Perspective.getCanvasTextLocation(client, g, lp, book.getShortName(), 120);
			if (textLoc != null)
			{
				OverlayUtil.renderTextLocation(g, textLoc, book.getShortName(), c);
			}
		}
	}
}
