package com.fastarceuuslibrary.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws the README's experience chart: XP per hour against skill level for Magic and Runecraft, at the
 * optimal policy's books/hour from a StrategyAnalysis report. A Book of Arcane Knowledge gives 15 x the
 * Magic level or 5 x the Runecraft level (OSRS Wiki). Writes light and dark SVGs and prints a table.
 * <p>
 * Args: report (default docs/analysis/agility-99.md), output directory (default docs/images).
 */
public class XpChart
{
	static final int MAGIC_PER_LEVEL = 15;
	static final int RUNECRAFT_PER_LEVEL = 5;
	static final int[] TABLE_LEVELS = {50, 60, 70, 80, 90, 99};

	public static void main(String[] args) throws Exception
	{
		Path report = Paths.get(args.length > 0 ? args[0] : "docs/analysis/agility-99.md");
		Path out = Paths.get(args.length > 1 ? args[1] : "docs/images");
		String md = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
		Matcher m = Pattern.compile("\\| Optimal \\(this plugin\\) \\|[^|]*\\|[^|]*\\|[^|]*\\| (\\d+) \\|").matcher(md);
		Matcher a = Pattern.compile("\\(agility (\\d+), (\\d+) layouts\\)").matcher(md);
		if (!m.find() || !a.find())
		{
			throw new IllegalArgumentException("Not a StrategyAnalysis report: " + report);
		}
		int booksPerHour = Integer.parseInt(m.group(1));
		String subtitle = String.format(Locale.ROOT,
			"Tick-perfect ceiling at %d books/hour (mean over %s layouts, Agility %s). A book gives 15 × Magic level or 5 × Runecraft level.",
			booksPerHour, a.group(2), a.group(1));
		Files.createDirectories(out);
		for (StrategyChart.Theme t : new StrategyChart.Theme[]{StrategyChart.LIGHT, StrategyChart.DARK})
		{
			Path file = out.resolve("xp-" + t.name + ".svg");
			Files.write(file, svg(t, subtitle, booksPerHour).getBytes(StandardCharsets.UTF_8));
			System.out.println("Wrote " + file);
		}
		System.out.println();
		System.out.println("| Level | Magic XP/hour | Runecraft XP/hour |");
		System.out.println("|---|---|---|");
		for (int level : TABLE_LEVELS)
		{
			System.out.printf(Locale.ROOT, "| %d | %,d | %,d |%n", level,
				booksPerHour * MAGIC_PER_LEVEL * level, booksPerHour * RUNECRAFT_PER_LEVEL * level);
		}
	}

	static String svg(StrategyChart.Theme t, String subtitle, int booksPerHour)
	{
		final int width = 760;
		final int x0 = 64;
		final int plotWidth = 560;
		final int top = 84;
		final int plotHeight = 200;
		final int yMax = 300_000;
		final int yStep = 50_000;
		int bottom = top + plotHeight;
		int height = bottom + 48;

		StringBuilder s = new StringBuilder();
		s.append(String.format(Locale.ROOT,
			"<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%d\" height=\"%d\" viewBox=\"0 0 %d %d\" role=\"img\" aria-labelledby=\"t d\">%n",
			width, height, width, height));
		s.append("<style>text{font-family:system-ui,-apple-system,\"Segoe UI\",sans-serif}.n{font-variant-numeric:tabular-nums}</style>\n");
		s.append(String.format(Locale.ROOT, "<rect width=\"%d\" height=\"%d\" rx=\"8\" fill=\"%s\"/>%n", width, height, t.surface));
		s.append(String.format(Locale.ROOT, "<text id=\"t\" x=\"16\" y=\"26\" font-size=\"16\" font-weight=\"600\" fill=\"%s\">Experience per hour by level</text>%n", t.ink));
		s.append(String.format(Locale.ROOT, "<text x=\"16\" y=\"46\" font-size=\"12.5\" fill=\"%s\">%s</text>%n", t.secondary, StrategyChart.esc(subtitle)));
		// Legend.
		legend(s, t, 16, 68, t.accent, "Magic");
		legend(s, t, 96, 68, t.second, "Runecraft");

		for (int v = 0; v <= yMax; v += yStep)
		{
			double y = bottom - (double) v / yMax * plotHeight;
			s.append(String.format(Locale.ROOT, "<line x1=\"%d\" y1=\"%.1f\" x2=\"%d\" y2=\"%.1f\" stroke=\"%s\" stroke-width=\"1\"/>%n",
				x0, y + 0.5, x0 + plotWidth, y + 0.5, v == 0 ? t.axis : t.grid));
			s.append(String.format(Locale.ROOT, "<text class=\"n\" x=\"%d\" y=\"%.1f\" font-size=\"11\" text-anchor=\"end\" dominant-baseline=\"central\" fill=\"%s\">%s</text>%n",
				x0 - 8, y + 0.5, t.secondary, compact(v)));
		}
		int[] xTicks = {1, 10, 20, 30, 40, 50, 60, 70, 80, 90, 99};
		for (int level : xTicks)
		{
			s.append(String.format(Locale.ROOT, "<text class=\"n\" x=\"%.1f\" y=\"%d\" font-size=\"11\" text-anchor=\"middle\" fill=\"%s\">%d</text>%n",
				x(level, x0, plotWidth), bottom + 18, t.secondary, level));
		}
		s.append(String.format(Locale.ROOT, "<text x=\"%.1f\" y=\"%d\" font-size=\"11\" text-anchor=\"middle\" fill=\"%s\">Skill level</text>%n",
			x0 + plotWidth / 2.0, bottom + 38, t.secondary));

		int magic99 = booksPerHour * MAGIC_PER_LEVEL * 99;
		int rc99 = booksPerHour * RUNECRAFT_PER_LEVEL * 99;
		line(s, t, t.accent, booksPerHour * MAGIC_PER_LEVEL, x0, plotWidth, bottom, plotHeight, yMax, "Magic", magic99);
		line(s, t, t.second, booksPerHour * RUNECRAFT_PER_LEVEL, x0, plotWidth, bottom, plotHeight, yMax, "Runecraft", rc99);

		s.append(String.format(Locale.ROOT, "<desc id=\"d\">%s Magic: %,d XP/hour at level 50, %,d at 99. Runecraft: %,d at 50, %,d at 99.</desc>%n",
			StrategyChart.esc(subtitle), booksPerHour * MAGIC_PER_LEVEL * 50, magic99, booksPerHour * RUNECRAFT_PER_LEVEL * 50, rc99));
		s.append("</svg>\n");
		return s.toString();
	}

	static double x(int level, int x0, int plotWidth)
	{
		return x0 + (level - 1) / 98.0 * plotWidth;
	}

	static void legend(StringBuilder s, StrategyChart.Theme t, int x, int y, String color, String name)
	{
		s.append(String.format(Locale.ROOT, "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" stroke=\"%s\" stroke-width=\"2\" stroke-linecap=\"round\"/>%n",
			x, y, x + 16, y, color));
		s.append(String.format(Locale.ROOT, "<text x=\"%d\" y=\"%d\" font-size=\"12.5\" dominant-baseline=\"central\" fill=\"%s\">%s</text>%n",
			x + 22, y, t.ink, name));
	}

	static void line(StringBuilder s, StrategyChart.Theme t, String color, int perLevel, int x0, int plotWidth, int bottom,
		int plotHeight, int yMax, String name, int end)
	{
		double xa = x(1, x0, plotWidth);
		double ya = bottom - (double) perLevel / yMax * plotHeight;
		double xb = x(99, x0, plotWidth);
		double yb = bottom - (double) end / yMax * plotHeight;
		s.append(String.format(Locale.ROOT, "<line x1=\"%.1f\" y1=\"%.1f\" x2=\"%.1f\" y2=\"%.1f\" stroke=\"%s\" stroke-width=\"2\" stroke-linecap=\"round\"/>%n",
			xa, ya, xb, yb, color));
		// End marker with a surface ring, then the direct label in text ink.
		s.append(String.format(Locale.ROOT, "<circle cx=\"%.1f\" cy=\"%.1f\" r=\"6\" fill=\"%s\"/><circle cx=\"%.1f\" cy=\"%.1f\" r=\"4\" fill=\"%s\"/>%n",
			xb, yb, t.surface, xb, yb, color));
		// No dominant-baseline here: some renderers don't apply it to a tspan. 0.35em centres the text.
		s.append(String.format(Locale.ROOT, "<text x=\"%.1f\" y=\"%.1f\" font-size=\"12.5\" fill=\"%s\">%s <tspan class=\"n\" font-weight=\"600\">%s</tspan></text>%n",
			xb + 12, yb + 12.5 * 0.35, t.ink, name, compact(end)));
	}

	static String compact(int v)
	{
		if (v == 0)
		{
			return "0";
		}
		return v % 1000 == 0 ? (v / 1000) + "K" : String.format(Locale.ROOT, "%.0fK", v / 1000.0);
	}
}
