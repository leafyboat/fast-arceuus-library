package com.fastarceuuslibrary.tools;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Measures how long the library's actions take, to the tick, from the plugin's timing log
 * ({@code FAL timing} lines, written by TimingLog when debug logging is on).
 * <p>
 * Every action is measured the way the route model counts it: ticks lost compared with running on.
 * The clock starts when the player reaches the tile they act from, or the tick after the click if they
 * clicked once already there, and stops the tick before they next move. So an action that let you
 * walk on the very next tick costs 0. The smallest values over many tries are the tick-perfect
 * durations; larger ones include reaction time.
 * <p>
 * Args: one or more log files, then optionally "trace" to print each measurement. Only ticks, tiles
 * and counts are printed, never chat text.
 */
public class TickTimings
{
	static final Pattern LINE = Pattern.compile("FAL timing t=(\\d+) (\\w+) (.*)$");
	/** A wait longer than this (ticks) before moving on means the player wasn't playing tick-perfect. */
	static final int IDLE = 30;

	static final class Pos
	{
		final int t;
		final int x;
		final int y;
		final int plane;

		Pos(int t, int x, int y, int plane)
		{
			this.t = t;
			this.x = x;
			this.y = y;
			this.plane = plane;
		}
	}

	static final class Ev
	{
		final int t;
		final String a;
		final String b;

		Ev(int t, String a, String b)
		{
			this.t = t;
			this.a = a;
			this.b = b;
		}
	}

	final List<Pos> pos = new ArrayList<>();
	final List<Ev> clicks = new ArrayList<>();
	final List<Ev> msgs = new ArrayList<>();
	final List<Ev> anims = new ArrayList<>();
	final Map<String, List<Integer>> results = new TreeMap<>();
	boolean trace;

	public static void main(String[] args) throws Exception
	{
		TickTimings tt = new TickTimings();
		int offset = 0;
		for (String a : args)
		{
			if (a.equals("trace"))
			{
				tt.trace = true;
				continue;
			}
			int last = -1;
			for (String line : Files.readAllLines(Paths.get(a)))
			{
				Matcher m = LINE.matcher(line);
				if (!m.find())
				{
					continue;
				}
				int raw = Integer.parseInt(m.group(1));
				if (raw < last)
				{
					// The tick counter restarted (login or world hop): keep the timeline increasing.
					offset += last + 1000;
				}
				last = raw;
				tt.add(raw + offset, m.group(2), m.group(3));
			}
			offset += last + 1000;
		}
		tt.measure();
		tt.print();
	}

	void add(int t, String kind, String details)
	{
		switch (kind)
		{
			case "pos":
				String[] p = details.split(" ");
				pos.add(new Pos(t, Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
				break;
			case "click":
				String[] c = details.split("\\|", 3);
				clicks.add(new Ev(t, c[0], c.length > 1 ? c[1] : ""));
				break;
			case "msg":
				String[] g = details.split("\\|", 2);
				msgs.add(new Ev(t, g[0], g.length > 1 ? g[1] : ""));
				break;
			case "anim":
				anims.add(new Ev(t, details, ""));
				break;
			default:
				break;
		}
	}

	void measure()
	{
		clickToMove();
		transports();
		searches();
		visits();
	}

	/** How soon a walk click moves the player: 1 tick if the tick numbers line up as assumed. */
	void clickToMove()
	{
		for (Ev c : clicks)
		{
			if (!c.a.equals("Walk here"))
			{
				continue;
			}
			Pos before = at(c.t);
			Pos next = after(c.t);
			if (before != null && next != null && next.t - c.t <= IDLE)
			{
				record("walk click -> first step", next.t - c.t);
			}
		}
		int steps = 0;
		int runs = 0;
		for (int i = 1; i < pos.size(); i++)
		{
			Pos a = pos.get(i - 1);
			Pos b = pos.get(i);
			if (b.t - a.t == 1 && a.plane == b.plane)
			{
				int d = Math.max(Math.abs(a.x - b.x), Math.abs(a.y - b.y));
				steps++;
				runs += d == 2 ? 1 : 0;
			}
		}
		System.out.printf(Locale.ROOT, "Moving ticks covering 2 tiles (running): %d of %d%n", runs, steps);
	}

	void transports()
	{
		for (int i = 1; i < pos.size(); i++)
		{
			Pos from = pos.get(i - 1);
			Pos to = pos.get(i);
			if (from.plane == to.plane)
			{
				continue;
			}
			Ev click = lastClick(to.t, "Jump-down", "Climb");
			if (click == null || to.t - click.t > IDLE)
			{
				continue;
			}
			String kind = click.a.equals("Jump-down") ? "railing jump " + from.plane + "->" + to.plane : "stairs";
			int start = Math.max(from.t, click.t + 1);
			Pos next = i + 1 < pos.size() ? pos.get(i + 1) : null;
			record(kind + ": start -> new floor", to.t - start);
			if (next != null && next.t - to.t <= IDLE)
			{
				record(kind + ": ticks lost", next.t - 1 - start);
			}
			trace("%s: arrive %d, click %d, land %d, move %d", kind, from.t, click.t, to.t, next == null ? -1 : next.t);
		}
	}

	void searches()
	{
		for (Ev m : msgs)
		{
			boolean found = m.a.equals("MESBOX") && m.b.startsWith("You find:");
			boolean empty = m.b.startsWith("You don't find anything useful here");
			if (!found && !empty)
			{
				continue;
			}
			Pos here = at(m.t);
			Ev click = lastClick(m.t, "Search");
			if (here == null || click == null || m.t - click.t > IDLE)
			{
				continue;
			}
			int start = Math.max(here.t, click.t + 1);
			Pos next = after(m.t);
			record("search: start -> result", m.t - start);
			Ev anim = firstAnimAfter(start - 1);
			if (anim != null && anim.t <= m.t)
			{
				record("search: start -> animation", anim.t - start);
			}
			if (next != null && next.t - m.t <= IDLE)
			{
				record("search: ticks lost", next.t - 1 - start);
			}
			trace("search: arrive %d, click %d, result %d, move %d", here.t, click.t, m.t, next == null ? -1 : next.t);
		}
	}

	/** Conversations with customers: runs of dialogue lines without the player moving. */
	void visits()
	{
		int i = 0;
		while (i < msgs.size())
		{
			Ev first = msgs.get(i);
			if (!first.a.equals("DIALOG"))
			{
				i++;
				continue;
			}
			int j = i;
			int lines = 1;
			boolean thanks = first.b.toLowerCase(Locale.ROOT).contains("thank");
			for (int k = i + 1; k < msgs.size(); k++)
			{
				Ev e = msgs.get(k);
				if (e.t - msgs.get(j).t > 10 || after(msgs.get(j).t) != null && after(msgs.get(j).t).t <= e.t)
				{
					break;
				}
				if (e.a.equals("DIALOG"))
				{
					j = k;
					lines++;
					thanks |= e.b.toLowerCase(Locale.ROOT).contains("thank");
				}
			}
			Ev last = msgs.get(j);
			Pos here = at(first.t);
			Ev click = lastClick(first.t, "Talk-to");
			Pos next = after(last.t);
			if (here != null && click != null && first.t - click.t <= IDLE)
			{
				int start = Math.max(here.t, click.t + 1);
				String kind = "talk, " + lines + " lines" + (thanks ? ", delivery" : "");
				record(kind + ": start -> first line", first.t - start);
				if (lines > 1)
				{
					record(kind + ": first -> last line", last.t - first.t);
				}
				if (next != null && next.t - last.t <= IDLE)
				{
					record(kind + ": ticks lost", next.t - 1 - start);
				}
				trace("%s: arrive %d, click %d, lines %d-%d, move %d", kind, here.t, click.t, first.t, last.t,
					next == null ? -1 : next.t);
			}
			i = j + 1;
		}
	}

	/** The player's tile at tick t: the last position change at or before it. */
	Pos at(int t)
	{
		Pos best = null;
		for (Pos p : pos)
		{
			if (p.t > t)
			{
				break;
			}
			best = p;
		}
		return best;
	}

	/** The first position change after tick t. */
	Pos after(int t)
	{
		for (Pos p : pos)
		{
			if (p.t > t)
			{
				return p;
			}
		}
		return null;
	}

	/** The last click at or before tick t whose option starts with one of the prefixes. */
	Ev lastClick(int t, String... options)
	{
		Ev best = null;
		for (Ev c : clicks)
		{
			if (c.t > t)
			{
				break;
			}
			for (String o : options)
			{
				if (c.a.startsWith(o))
				{
					best = c;
				}
			}
		}
		return best;
	}

	Ev firstAnimAfter(int t)
	{
		for (Ev a : anims)
		{
			if (a.t > t && !a.a.equals("-1"))
			{
				return a;
			}
		}
		return null;
	}

	void record(String what, int ticks)
	{
		results.computeIfAbsent(what, k -> new ArrayList<>()).add(ticks);
	}

	void trace(String format, Object... args)
	{
		if (trace)
		{
			System.out.println(String.format(Locale.ROOT, format, args));
		}
	}

	void print()
	{
		System.out.printf(Locale.ROOT, "%-46s %4s %4s %6s  %s%n", "Measurement (ticks)", "n", "min", "median", "counts by value");
		for (Map.Entry<String, List<Integer>> e : results.entrySet())
		{
			List<Integer> v = new ArrayList<>(e.getValue());
			Collections.sort(v);
			Map<Integer, Integer> hist = new TreeMap<>();
			for (int x : v)
			{
				hist.merge(x, 1, Integer::sum);
			}
			StringBuilder h = new StringBuilder();
			int shown = 0;
			for (Map.Entry<Integer, Integer> b : hist.entrySet())
			{
				if (shown++ == 6)
				{
					h.append(" ...");
					break;
				}
				h.append(' ').append(b.getKey()).append(':').append(b.getValue());
			}
			System.out.printf(Locale.ROOT, "%-46s %4d %4d %6.1f %s%n", e.getKey(), v.size(), v.get(0), median(v), h);
		}
	}

	static double median(List<Integer> sorted)
	{
		int n = sorted.size();
		return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
	}
}
