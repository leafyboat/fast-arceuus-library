package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.InventoryAdvice;
import com.fastarceuuslibrary.core.LayoutMemory;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.RequestTracker;
import com.fastarceuuslibrary.core.plan.Plan;
import com.fastarceuuslibrary.core.solver.Solution;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Locale;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/** Text summary: layout status, request, what to do next, and rates. */
class RouteInfoOverlay extends OverlayPanel
{
	private static final Color GOOD = new Color(0, 255, 128);
	private static final Color MUTED = new Color(180, 180, 180);

	private final FastArceuusLibraryPlugin plugin;
	private final FastArceuusLibraryConfig config;

	@Inject
	RouteInfoOverlay(FastArceuusLibraryPlugin plugin, FastArceuusLibraryConfig config)
	{
		super(plugin);
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
		panelComponent.setPreferredSize(new Dimension(190, 0));
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		if (!plugin.isInLibrary() || !config.showInfoBox())
		{
			return null;
		}
		RouteService.Snapshot snap = plugin.getRouteService().getSnapshot();
		panelComponent.getChildren().add(TitleComponent.builder().text("Arceuus Library").build());

		boolean layoutKnown = snap.getLayout() != null;
		if (!layoutKnown)
		{
			int left = plugin.getTracker().candidateCount();
			line("Layout", left == LibraryData.LAYOUT_COUNT ? "unknown" : left + " possible", Color.WHITE);
		}
		else if (plugin.getTracker().isUnconfirmed())
		{
			// Remembered from earlier; the next search that finds a book confirms it.
			LayoutMemory.Entry e = plugin.getLayoutMemory().get(plugin.getClient().getWorld());
			long mins = e == null ? 0 : Math.max(0, (System.currentTimeMillis() - e.getConfirmedAt()) / 60_000);
			line("Layout", "remembered (" + mins + " min)", Color.YELLOW);
		}
		else
		{
			switch (snap.getStatus())
			{
				case SOLVING:
					line("Layout", "found, optimising...", Color.YELLOW);
					break;
				case FAILED:
					line("Layout", "found (optimiser failed)", Color.RED);
					break;
				default:
					line("Layout", "found", GOOD);
			}
		}

		Book req = plugin.getRequestBook();
		Customer reqCustomer = plugin.getRequestCustomer();
		RequestTracker requests = plugin.getRequests();
		boolean held = req != null && (plugin.getInventoryMask() & req.bit()) != 0;
		if (!requests.isKnown())
		{
			line("Request", "unknown", Color.YELLOW);
			note("Talk to " + names(requests.candidates()) + " to check your request", Color.YELLOW);
		}
		else if (req != null && reqCustomer != null)
		{
			// Book and customer on separate lines: together they're too wide for the panel and wrap.
			Color c = held ? GOOD : Color.WHITE;
			line("Request", req.getShortName(), c);
			line("For", shortName(reqCustomer), c);
		}
		else
		{
			line("Request", "none", MUTED);
		}
		line("Books held", Integer.bitCount(plugin.getInventoryMask() & Book.ALL_REQUESTABLE) + " / " + Book.REQUESTABLE_COUNT, Color.WHITE);
		if (plugin.getReading() == InventoryAdvice.Reading.NEED_SPACE)
		{
			note("Read reward books for space", Color.YELLOW);
		}

		if (!layoutKnown)
		{
			if (requests.isKnown() && held)
			{
				note("Deliver it to " + shortName(reqCustomer), GOOD);
			}
			List<Plan.Stop> stops = snap.getPlan().getStops();
			if (config.guideSearch() && !stops.isEmpty() && stops.get(0).getType() == Plan.StopType.EXPLORE)
			{
				int slot = stops.get(0).getSlot();
				int[] hits = plugin.getBookcaseHitCounts();
				int candidates = plugin.getTracker().candidateCount();
				String chance = hits.length > slot && candidates > 0
					? " " + Math.round(100.0 * Math.min(candidates, hits[slot]) / candidates) + "%" : "";
				line("Next", "search (" + floor(slot) + ")" + chance, opaque(config.nextColor()));
			}
			else
			{
				note("Search bookcases to locate the books", MUTED);
			}
			return super.render(g);
		}

		Plan plan = snap.getPlan();
		describe(plan);

		Solution sol = snap.getSolution();
		if (sol != null)
		{
			line("Optimal rate", String.format(Locale.ROOT, "%.0f books/h", sol.booksPerHour(config.dialogueTicks())), MUTED);
		}
		double session = plugin.sessionBooksPerHour();
		if (plugin.getDeliveries() > 0)
		{
			String rate = session > 0 ? String.format(Locale.ROOT, ", %.0f/h", session) : "";
			line("Session", plugin.getDeliveries() + " books" + rate, MUTED);
		}
		return super.render(g);
	}

	private void describe(Plan plan)
	{
		List<Plan.Stop> stops = plan.getStops();
		if (stops.isEmpty())
		{
			return;
		}
		Plan.Stop next = stops.get(0);
		Color nextColor = opaque(config.nextColor());
		switch (next.getType())
		{
			case SEARCH:
				line("Next", next.getBook().getShortName() + " (" + floor(next.getSlot()) + ")", nextColor);
				break;
			case DELIVER:
				line("Next", "deliver to " + shortName(next.getCustomer()), GOOD);
				break;
			default:
				line("Next", "ask " + shortName(next.getCustomer()), nextColor);
				break;
		}

		// The trip as a whole: how many books, where it ends, and how long it takes.
		int books = 0;
		for (Plan.Stop s : stops)
		{
			books += s.getType() == Plan.StopType.SEARCH ? 1 : 0;
		}
		Plan.Stop end = stops.get(stops.size() - 1);
		String eta = String.format(Locale.ROOT, " ~%.0fs", plan.getLegHalfTicks() * 0.3);
		String count = books + (books == 1 ? " book" : " books");
		if (plan.getReason() == Plan.Reason.FETCH)
		{
			line("Trip", count + ", deliver" + eta, Color.WHITE);
		}
		else if (plan.getReason() == Plan.Reason.NEXT_CUSTOMER && books > 0)
		{
			line("Lap", count + eta, Color.YELLOW);
			line("Then ask", shortName(end.getCustomer()), Color.YELLOW);
		}

		if (!config.showFullRoute())
		{
			return;
		}
		for (int i = 0; i < stops.size() && i < 6; i++)
		{
			Plan.Stop s = stops.get(i);
			if (s.getType() == Plan.StopType.SEARCH)
			{
				line((i + 1) + ".", s.getBook().getShortName() + " (" + floor(s.getSlot()) + ")", i == 0 ? nextColor : Color.WHITE);
			}
		}
		if (config.showFollowUp() && !plan.getFollowUp().isEmpty())
		{
			List<Plan.Stop> f = plan.getFollowUp();
			Plan.Stop ask = f.get(f.size() - 1);
			int restock = f.size() - 1;
			if (restock > 0)
			{
				line("Then restock", restock + (restock == 1 ? " book" : " books"), MUTED);
			}
			line("Then ask", shortName(ask.getCustomer()), MUTED);
		}
	}

	private static Color opaque(Color c)
	{
		return new Color(c.getRed(), c.getGreen(), c.getBlue());
	}

	private static String floor(int slot)
	{
		switch (LibraryData.plane(slot))
		{
			case 0:
				return "ground";
			case 1:
				return "middle";
			default:
				return "top";
		}
	}

	private static String names(int customerMask)
	{
		StringBuilder sb = new StringBuilder();
		int n = Integer.bitCount(customerMask);
		int seen = 0;
		for (Customer c : Customer.values())
		{
			if ((customerMask & (1 << c.ordinal())) == 0)
			{
				continue;
			}
			if (seen > 0)
			{
				sb.append(seen == n - 1 ? " or " : ", ");
			}
			sb.append(shortName(c));
			seen++;
		}
		return sb.toString();
	}

	private static String shortName(Customer c)
	{
		return c == Customer.GRACKLEBONE ? "Gracklebone" : c.getDisplayName();
	}

	/** A full-width line of text. */
	private void note(String text, Color color)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(text).leftColor(color).build());
	}

	private void line(String left, String right, Color color)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).rightColor(color).build());
	}
}
