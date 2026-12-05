package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.solver.PolicySolver;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Simulator;
import com.fastarceuuslibrary.core.solver.Solution;
import com.fastarceuuslibrary.core.solver.TripTable;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the timing model against a real session: reads the chat lines RuneLite logs at debug level
 * (customer dialogue, books found, books read, potions) and compares the time actually taken between
 * stops with the model's time for the same path. Logs stay local; only aggregates are printed.
 * <p>
 * Args: log file, layout id, window start (HH:MM:SS, after the layout was found), window end
 * (HH:MM:SS or "-"), Agility level (default 99).
 */
public class PlaylogCheck
{
	static final Pattern LINE = Pattern.compile("^\\d{4}-\\d\\d-\\d\\d (\\d\\d):(\\d\\d):(\\d\\d) \\S+ .*Chat message type (\\w+): (.*)$");
	static final int SEARCH_TICKS = Timing.SEARCH;
	static final int DIALOGUE_TICKS = Timing.DIALOGUE_PER_BOOK;
	/** A gap this long between stops (seconds) is a break, not play. */
	static final int BREAK_SECONDS = 60;

	enum Kind
	{
		REQUEST, DELIVERED, HELD, NOT_HELD, BUSY, FIND, EMPTY, READ, DRINK
	}

	static final class Event
	{
		int t;
		Kind kind;
		Customer customer;
		Book book;
	}

	/** A stop: a run of dialogue with one customer, or a bookcase where a book was found. */
	static final class Stop
	{
		int start;
		int end;
		Customer customer;
		Book book;
		int deliveries;
		int requests;
		int held;
		int reads;
		int drinks;
	}

	public static void main(String[] a) throws Exception
	{
		String file = a[0];
		Layout layout = Layout.byId(Integer.parseInt(a[1]));
		int from = a.length > 2 ? seconds(a[2]) : 0;
		int to = a.length > 3 && !a[3].equals("-") ? seconds(a[3]) : Integer.MAX_VALUE;
		int agility = a.length > 4 ? Integer.parseInt(a[4]) : 99;

		List<Event> events = parse(Files.readAllLines(Paths.get(file)), from, to);
		List<Stop> stops = stops(events);
		boolean trace = a.length > 5 && a[5].equals("trace");
		if (trace)
		{
			for (Stop s : stops)
			{
				System.out.printf(Locale.ROOT, "%s-%s %s %s req=%d held=%d del=%d reads=%d%n", clock(s.start), clock(s.end),
					s.customer, s.book, s.requests, s.held, s.deliveries, s.reads);
			}
		}

		LibraryGraph g = LibraryGraph.create(new MovementSettings(true, Timing.STAIRS, Timing.RAILING, agility));
		RouteCosts rc = RouteCosts.build(g, layout, SEARCH_TICKS);
		TripTable trips = new TripTable(rc);
		Solution sol = new PolicySolver(trips, 4, 1e-3, () -> false).solve(rc);

		// Segment by segment: actual seconds against modelled travel (+ search when arriving at a bookcase).
		String[] names = {"customer -> customer", "customer -> bookcase", "bookcase -> customer", "bookcase -> bookcase"};
		double[] actual = new double[4];
		double[] model = new double[4];
		int[] count = new int[4];
		double readSlow = 0;
		int readSegs = 0;
		double plainSlow = 0;
		int plainSegs = 0;
		int breaks = 0;
		int breakSeconds = 0;
		for (int i = 0; i + 1 < stops.size(); i++)
		{
			Stop x = stops.get(i);
			Stop y = stops.get(i + 1);
			int gap = y.start - x.end;
			if (gap > BREAK_SECONDS)
			{
				breaks++;
				breakSeconds += gap;
				continue;
			}
			int type = (x.customer != null ? 0 : 2) + (y.customer != null ? 0 : 1);
			int halfTicks = travel(rc, x, y) + (y.book != null ? 2 * SEARCH_TICKS : 0);
			actual[type] += gap;
			model[type] += halfTicks * 0.3;
			count[type]++;
			double slow = gap - halfTicks * 0.3;
			if (trace)
			{
				System.out.printf(Locale.ROOT, "  %s %-22s %3d s actual, %5.1f s model%s%n", clock(x.end), names[type], gap, halfTicks * 0.3,
					x.reads + x.drinks > 0 ? "  (" + x.reads + " read, " + x.drinks + " drink)" : "");
			}
			// Reads and drinks are logged against the stop they follow, i.e. this segment.
			if (x.reads > 0 || x.drinks > 0)
			{
				readSlow += slow;
				readSegs++;
			}
			else
			{
				plainSlow += slow;
				plainSegs++;
			}
		}

		int deliveries = 0;
		int requests = 0;
		int held = 0;
		int finds = 0;
		int reads = 0;
		int drinks = 0;
		double dialogue = 0;
		for (Stop s : stops)
		{
			deliveries += s.deliveries;
			requests += s.requests;
			held += s.held;
			finds += s.book != null ? 1 : 0;
			reads += s.reads;
			drinks += s.drinks;
			dialogue += s.customer != null ? s.end - s.start : 0;
		}
		int span = stops.get(stops.size() - 1).end - stops.get(0).start;
		int played = span - breakSeconds;

		System.out.printf(Locale.ROOT, "Layout %d, Agility %d: model optimum %.2f travel ticks/book, %.0f books/h with %d dialogue ticks%n",
			layout.id(), agility, sol.getGain() / 2, sol.booksPerHour(DIALOGUE_TICKS), DIALOGUE_TICKS);
		System.out.printf(Locale.ROOT, "Window %s-%s: %d stops, %d deliveries, %d requests (%d already held), %d books found, %d read, %d drinks%n",
			clock(stops.get(0).start), clock(stops.get(stops.size() - 1).end), stops.size(), deliveries, requests, held, finds, reads, drinks);
		System.out.printf(Locale.ROOT, "Played %d s (%d breaks over %d s left out): %.0f books/h%n",
			played, breaks, breakSeconds, deliveries * 3600.0 / played);
		System.out.println();
		System.out.println("Segment                 n   actual s   model s   actual-model per segment");
		double totalActual = 0;
		double totalModel = 0;
		for (int k = 0; k < 4; k++)
		{
			totalActual += actual[k];
			totalModel += model[k];
			System.out.printf(Locale.ROOT, "%-22s %3d   %7.0f   %7.0f   %+5.1f s (%+4.1f ticks)%n", names[k], count[k], actual[k], model[k],
				count[k] == 0 ? 0 : (actual[k] - model[k]) / count[k], count[k] == 0 ? 0 : (actual[k] - model[k]) / count[k] / 0.6);
		}
		System.out.printf(Locale.ROOT, "Segments with a read or drink: %+.1f s each vs %+.1f s without (n = %d / %d)%n",
			readSegs == 0 ? 0 : readSlow / readSegs, plainSegs == 0 ? 0 : plainSlow / plainSegs, readSegs, plainSegs);
		System.out.printf(Locale.ROOT, "Time talking (first to last line at a customer): %.0f s, %.1f ticks per delivery%n",
			dialogue, dialogue / 0.6 / deliveries);
		double perBookActual = played / 0.6 / deliveries;
		double perBookTravel = totalModel / 0.6 / deliveries;
		double overhead = perBookActual - perBookTravel;
		System.out.printf(Locale.ROOT, "Per delivery: %.1f ticks actual = %.1f modelled travel+search + %.1f everything else (model assumes %d)%n",
			perBookActual, perBookTravel, overhead, DIALOGUE_TICKS);
		System.out.printf(Locale.ROOT, "Same path, model timings: %.0f books/h; actual %.0f books/h (%+.1f%%)%n",
			6000 / (perBookTravel + DIALOGUE_TICKS), 6000 / perBookActual, 100 * ((6000 / perBookActual) / (6000 / (perBookTravel + DIALOGUE_TICKS)) - 1));

		// How much the request draw alone moves the rate over a session this long.
		Simulator.Stats all = Simulator.run(trips, strategy(sol), 200_000, 1000, 1);
		double[] rates = new double[2000];
		for (int i = 0; i < rates.length; i++)
		{
			Simulator.Stats st = Simulator.run(trips, strategy(sol), Math.max(1, deliveries), 200, 100 + i);
			rates[i] = 6000 / (st.halfTicksPerBook() / 2 + DIALOGUE_TICKS);
		}
		Arrays.sort(rates);
		System.out.printf(Locale.ROOT, "Model: %.0f%% of requests already held; over %d deliveries the rate varies %.0f-%.0f books/h (10th-90th percentile)%n",
			100.0 * all.instantDeliveries / all.requests, deliveries, rates[rates.length / 10], rates[rates.length * 9 / 10]);
		System.out.printf(Locale.ROOT, "Actual: %.0f%% of requests already held; travel+search per delivery %.1f ticks vs %.1f long-run optimum%n",
			100.0 * held / Math.max(1, requests), perBookTravel, sol.getGain() / 2);
	}

	static com.fastarceuuslibrary.core.solver.PolicyEvaluator.Strategy strategy(Solution sol)
	{
		return new com.fastarceuuslibrary.core.solver.PolicyEvaluator.Strategy()
		{
			public int forcedTrip(int c, int inv, int r)
			{
				return sol.forcedTrip(c, inv, r);
			}

			public int restock(int c, int inv)
			{
				return sol.restockCustomer(c, inv) << RouteCosts.BOOKS | sol.restockBooks(c, inv);
			}
		};
	}

	static int travel(RouteCosts rc, Stop x, Stop y)
	{
		if (x.customer != null && y.customer != null)
		{
			return rc.customerToCustomer(x.customer.ordinal(), y.customer.ordinal());
		}
		if (x.customer != null)
		{
			return rc.customerToBook(x.customer.ordinal(), y.book.ordinal());
		}
		if (y.customer != null)
		{
			return rc.bookToCustomer(x.book.ordinal(), y.customer.ordinal());
		}
		return rc.bookToBook(x.book.ordinal(), y.book.ordinal());
	}

	static List<Event> parse(List<String> lines, int from, int to)
	{
		List<Event> out = new ArrayList<>();
		for (String line : lines)
		{
			Matcher m = LINE.matcher(line);
			if (!m.matches())
			{
				continue;
			}
			int t = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
			if (t < from || t > to)
			{
				continue;
			}
			String type = m.group(4);
			String text = m.group(5).replaceAll("<[^>]*>", "");
			Event e = new Event();
			e.t = t;
			if (type.equals("DIALOG"))
			{
				int bar = text.indexOf('|');
				String who = bar < 0 ? "" : text.substring(0, bar);
				String said = bar < 0 ? text : text.substring(bar + 1);
				e.customer = customer(who);
				if (e.customer == null)
				{
					// The player's own line.
					if (said.startsWith("I just happen to have a copy"))
					{
						e.kind = Kind.HELD;
					}
					else if (said.startsWith("I'll see what I can do"))
					{
						e.kind = Kind.NOT_HELD;
					}
					else
					{
						continue;
					}
				}
				else if (said.contains("Thank") || said.contains("thank"))
				{
					e.kind = Kind.DELIVERED;
				}
				else if ((e.book = Book.findTitleIn(said)) != null)
				{
					e.kind = Kind.REQUEST;
				}
				else
				{
					e.kind = Kind.BUSY;
				}
			}
			else if (text.startsWith("You find:"))
			{
				e.kind = Kind.FIND;
				e.book = Book.findTitleIn(text);
				if (e.book == null || !e.book.isRequestable())
				{
					continue;
				}
			}
			else if (text.startsWith("You don't find anything useful"))
			{
				e.kind = Kind.EMPTY;
			}
			else if (text.startsWith("You learn some secrets"))
			{
				e.kind = Kind.READ;
			}
			else if (text.startsWith("You drink some of your"))
			{
				e.kind = Kind.DRINK;
			}
			else
			{
				continue;
			}
			out.add(e);
		}
		return out;
	}

	static List<Stop> stops(List<Event> events)
	{
		List<Stop> out = new ArrayList<>();
		Stop cur = null;
		Customer lastSpeaker = null;
		for (Event e : events)
		{
			switch (e.kind)
			{
				case READ:
				case DRINK:
					if (cur != null)
					{
						cur.reads += e.kind == Kind.READ ? 1 : 0;
						cur.drinks += e.kind == Kind.DRINK ? 1 : 0;
					}
					break;
				case EMPTY:
					break;
				case FIND:
					cur = new Stop();
					cur.start = cur.end = e.t;
					cur.book = e.book;
					out.add(cur);
					lastSpeaker = null;
					break;
				case HELD:
				case NOT_HELD:
					if (cur != null && cur.customer != null)
					{
						cur.end = e.t;
						cur.held += e.kind == Kind.HELD ? 1 : 0;
					}
					break;
				default:
					// A customer line: same visit if it's the same customer shortly after, else a new stop.
					if (cur == null || cur.customer != e.customer || lastSpeaker != e.customer || e.t - cur.end > 4)
					{
						cur = new Stop();
						cur.start = e.t;
						cur.customer = e.customer;
						out.add(cur);
					}
					cur.end = e.t;
					lastSpeaker = e.customer;
					cur.requests += e.kind == Kind.REQUEST ? 1 : 0;
					cur.deliveries += e.kind == Kind.DELIVERED ? 1 : 0;
			}
		}
		return out;
	}

	static Customer customer(String name)
	{
		for (Customer c : Customer.values())
		{
			if (c.getDisplayName().equals(name))
			{
				return c;
			}
		}
		return null;
	}

	static int seconds(String hms)
	{
		String[] p = hms.split(":");
		return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + Integer.parseInt(p[2]);
	}

	static String clock(int s)
	{
		return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
	}
}
