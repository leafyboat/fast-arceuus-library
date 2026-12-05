package com.fastarceuuslibrary.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws the README's strategy chart from a StrategyAnalysis report: books/hour per strategy as ranked
 * horizontal bars, the plugin's policy in the accent colour and the others in gray. Writes a light and
 * a dark SVG, which the README picks between with a {@code <picture>} element.
 * <p>
 * Args: report (default docs/analysis/agility-99.md), output directory (default docs/images).
 */
public class StrategyChart
{
	/** Report row name -> chart label, in chart order. Rows not listed are left out. */
	static final Map<String, String> SHOWN = new LinkedHashMap<>();

	static
	{
		SHOWN.put("Optimal (this plugin)", "This plugin (optimal policy)");
		SHOWN.put("Collect all missing when forced", "Collect every missing book when forced");
		SHOWN.put("Grab nearby (detour <= 5 ticks)", "Grab books near the requested one");
		SHOWN.put("Naive (requested book only)", "Fetch only the requested book");
	}

	static final class Theme
	{
		final String name;
		final String surface;
		final String ink;
		final String secondary;
		final String grid;
		final String axis;
		final String accent;
		final String muted;
		/** Second categorical series (orange), after the accent (blue). */
		final String second;

		Theme(String name, String surface, String ink, String secondary, String grid, String axis, String accent, String muted,
			String second)
		{
			this.name = name;
			this.surface = surface;
			this.ink = ink;
			this.secondary = secondary;
			this.grid = grid;
			this.axis = axis;
			this.accent = accent;
			this.muted = muted;
			this.second = second;
		}
	}

	static final Theme LIGHT = new Theme("light", "#ffffff", "#191919", "#666666", "#e7e7e7", "#c2c2c2", "#257de0", "#9c9c9c", "#f47230");
	static final Theme DARK = new Theme("dark", "#191919", "#efefef", "#9c9c9c", "#303030", "#474747", "#338ced", "#666666", "#e76624");

	public static void main(String[] args) throws Exception
	{
		Path report = Paths.get(args.length > 0 ? args[0] : "docs/analysis/agility-99.md");
		Path out = Paths.get(args.length > 1 ? args[1] : "docs/images");
		String md = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
		Matcher h = Pattern.compile("\\(agility (\\d+), (\\d+) layouts\\)").matcher(md);
		if (!h.find())
		{
			throw new IllegalArgumentException("Not a StrategyAnalysis report: " + report);
		}
		String subtitle = String.format(Locale.ROOT,
			"Mean over %s layouts, Agility %s, tick-perfect play. Every strategy uses the same measured action times.",
			h.group(2), h.group(1));

		Map<String, Integer> rates = new LinkedHashMap<>();
		for (String line : md.split("\n"))
		{
			String[] cells = line.split("\\|");
			if (cells.length >= 7 && SHOWN.containsKey(cells[1].trim()))
			{
				rates.put(cells[1].trim(), Integer.parseInt(cells[5].trim()));
			}
		}
		if (rates.size() != SHOWN.size())
		{
			throw new IllegalArgumentException("Missing strategies in " + report + ": found " + rates.keySet());
		}
		Files.createDirectories(out);
		for (Theme t : new Theme[]{LIGHT, DARK})
		{
			Path file = out.resolve("strategies-" + t.name + ".svg");
			Files.write(file, svg(t, subtitle, rates).getBytes(StandardCharsets.UTF_8));
			System.out.println("Wrote " + file);
		}
	}

	static String svg(Theme t, String subtitle, Map<String, Integer> rates)
	{
		final int width = 760;
		final int labelRight = 292;
		final int x0 = 304;
		final int plotWidth = 400;
		final int top = 64;
		final int row = 36;
		final int bar = 20;
		final int max = 200;
		final int step = 50;
		int rows = rates.size();
		int bottom = top + rows * row;
		int height = bottom + 34;

		List<String> desc = new ArrayList<>();
		StringBuilder s = new StringBuilder();
		s.append(String.format(Locale.ROOT,
			"<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%d\" height=\"%d\" viewBox=\"0 0 %d %d\" role=\"img\" aria-labelledby=\"t d\">%n",
			width, height, width, height));
		s.append("<style>text{font-family:system-ui,-apple-system,\"Segoe UI\",sans-serif}.n{font-variant-numeric:tabular-nums}</style>\n");
		s.append(String.format(Locale.ROOT, "<rect width=\"%d\" height=\"%d\" rx=\"8\" fill=\"%s\"/>%n", width, height, t.surface));
		s.append(String.format(Locale.ROOT, "<text id=\"t\" x=\"16\" y=\"26\" font-size=\"16\" font-weight=\"600\" fill=\"%s\">Books per hour by strategy</text>%n", t.ink));
		s.append(String.format(Locale.ROOT, "<text x=\"16\" y=\"46\" font-size=\"12.5\" fill=\"%s\">%s</text>%n", t.secondary, esc(subtitle)));

		for (int v = 0; v <= max; v += step)
		{
			double x = x0 + (double) v / max * plotWidth;
			String color = v == 0 ? t.axis : t.grid;
			s.append(String.format(Locale.ROOT, "<line x1=\"%.1f\" y1=\"%d\" x2=\"%.1f\" y2=\"%d\" stroke=\"%s\" stroke-width=\"1\"/>%n",
				x + 0.5, top - 6, x + 0.5, bottom, color));
			s.append(String.format(Locale.ROOT, "<text class=\"n\" x=\"%.1f\" y=\"%d\" font-size=\"11\" text-anchor=\"middle\" fill=\"%s\">%d</text>%n",
				x + 0.5, bottom + 18, t.secondary, v));
		}

		int i = 0;
		for (Map.Entry<String, Integer> e : rates.entrySet())
		{
			boolean hero = i == 0;
			String label = SHOWN.get(e.getKey());
			int value = e.getValue();
			double yMid = top + i * row + row / 2.0;
			double y = yMid - bar / 2.0;
			double x1 = x0 + (double) value / max * plotWidth;
			s.append(String.format(Locale.ROOT,
				"<text x=\"%d\" y=\"%.1f\" font-size=\"13\" text-anchor=\"end\" dominant-baseline=\"central\" fill=\"%s\"%s>%s</text>%n",
				labelRight, yMid, t.ink, hero ? " font-weight=\"600\"" : "", esc(label)));
			// Square at the baseline, 4px rounded at the data end.
			s.append(String.format(Locale.ROOT,
				"<path d=\"M%d %.1fH%.1fa4 4 0 0 1 4 4V%.1fa4 4 0 0 1 -4 4H%dZ\" fill=\"%s\"/>%n",
				x0 + 1, y, x1 - 4, y + bar - 4, x0 + 1, hero ? t.accent : t.muted));
			s.append(String.format(Locale.ROOT,
				"<text class=\"n\" x=\"%.1f\" y=\"%.1f\" font-size=\"13\" dominant-baseline=\"central\" fill=\"%s\"%s>%d</text>%n",
				x1 + 8, yMid, hero ? t.ink : t.secondary, hero ? " font-weight=\"600\"" : "", value));
			desc.add(label + ": " + value);
			i++;
		}
		s.append(String.format(Locale.ROOT, "<desc id=\"d\">%s. %s</desc>%n", esc(subtitle), esc(String.join("; ", desc))));
		s.append("</svg>\n");
		return s.toString();
	}

	static String esc(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}
}
