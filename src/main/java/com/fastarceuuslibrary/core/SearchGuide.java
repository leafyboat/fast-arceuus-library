package com.fastarceuuslibrary.core;

import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.NavGraph;
import java.util.BitSet;
import lombok.Value;

/**
 * Picks the bookcase to search next while the layout is still unknown.
 * <p>
 * Every remaining candidate layout predicts what a search of each bookcase would show: a particular
 * book, or nothing. A bookcase is worth searching when the candidates disagree about it, because the
 * result rules out the ones that predicted wrong. The guide scores each bookcase by the information
 * its search gives (the entropy of the predicted results, in bits) per half-tick of walking there and
 * searching, and suggests the best one. See docs/decisions.md (D-014) for how this compared with
 * simpler rules.
 * <p>
 * A book the player already holds still shows up when searched, so held books count like any other.
 * Varlamore Envoy is left out: it only shows up for players who have started its quest.
 */
public final class SearchGuide
{
	private static final int BOOKS = Book.REQUESTABLE_COUNT;

	/** Physical bookcase of each requestable book, for every layout id. */
	private static final short[][] PHYS = new short[LibraryData.LAYOUT_COUNT][BOOKS];

	static
	{
		for (int id = 0; id < LibraryData.LAYOUT_COUNT; id++)
		{
			Layout l = Layout.byId(id);
			for (int b = 0; b < BOOKS; b++)
			{
				PHYS[id][b] = (short) LibraryData.physical(l.slotOf(b));
			}
		}
	}

	private SearchGuide()
	{
	}

	/** What the candidates predict for each bookcase. */
	@Value
	public static class Forecast
	{
		/** Number of candidate layouts. */
		int candidates;
		/** Per physical slot: candidates that predict a book there. */
		int[] hits;
		/** Per physical slot: information a search there gives, in bits. */
		double[] bits;
	}

	/** The suggested bookcase. */
	@Value
	public static class Pick
	{
		/** Physical slot of the bookcase. */
		int slot;
		/** Chance the search finds a book. */
		double findChance;
		/** Half-ticks to walk there from where the player is. */
		int travel;
	}

	public static Forecast forecast(BitSet candidates)
	{
		int n = candidates.cardinality();
		int[] hits = new int[LibraryData.SLOT_COUNT];
		int[] counts = new int[LibraryData.SLOT_COUNT * BOOKS];
		for (int id = candidates.nextSetBit(0); id >= 0; id = candidates.nextSetBit(id + 1))
		{
			short[] phys = PHYS[id];
			for (int b = 0; b < BOOKS; b++)
			{
				int p = phys[b];
				if (sharesBookcase(phys, b))
				{
					// Two books in one (duplicated) bookcase: count the bookcase once, under the first book.
					continue;
				}
				hits[p]++;
				counts[p * BOOKS + b]++;
			}
		}
		double[] bits = new double[LibraryData.SLOT_COUNT];
		if (n > 1)
		{
			double log2n = log2(n);
			for (int p = 0; p < LibraryData.SLOT_COUNT; p++)
			{
				if (hits[p] == 0)
				{
					continue;
				}
				// H = log2 n - (1/n) * sum over results of c * log2 c
				double sum = xlog2x(n - hits[p]);
				for (int b = 0; b < BOOKS; b++)
				{
					sum += xlog2x(counts[p * BOOKS + b]);
				}
				bits[p] = Math.max(0, log2n - sum / n);
			}
		}
		return new Forecast(n, hits, bits);
	}

	/**
	 * The bookcase with the most information per half-tick, or null when no search can tell the
	 * candidates apart.
	 *
	 * @param searched   {@link LayoutTracker#searchedBookcases()}: searching a bookcase again shows the same thing
	 * @param travel     half-ticks from the player to each bookcase's search tiles, by slot ({@link NavGraph#INF} if unreachable)
	 * @param searchCost half-ticks spent on each search
	 */
	public static Pick next(BitSet candidates, int[] searched, int[] travel, int searchCost)
	{
		Forecast f = forecast(candidates);
		double[] bits = f.getBits();
		int best = -1;
		double bestScore = 0;
		for (int p = 0; p < LibraryData.SLOT_COUNT; p++)
		{
			if (LibraryData.physical(p) != p || searched[p] != LayoutTracker.UNSEARCHED || bits[p] <= 1e-9
				|| travel[p] >= NavGraph.INF)
			{
				continue;
			}
			double score = bits[p] / (travel[p] + searchCost);
			if (score > bestScore + 1e-12 || (best >= 0 && score > bestScore - 1e-12 && travel[p] < travel[best]))
			{
				bestScore = Math.max(score, bestScore);
				best = p;
			}
		}
		if (best < 0)
		{
			return null;
		}
		return new Pick(best, (double) f.getHits()[best] / f.getCandidates(), travel[best]);
	}

	/** Half-ticks from {@code node} to a search tile of every bookcase, by slot. */
	public static int[] travelFrom(LibraryGraph graph, int node)
	{
		int[] dist = graph.getNav().distancesFrom(node);
		int[] travel = new int[LibraryData.SLOT_COUNT];
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot++)
		{
			int best = NavGraph.INF;
			for (int t : graph.slotTiles(LibraryData.physical(slot)))
			{
				best = Math.min(best, dist[t]);
			}
			travel[slot] = NavGraph.wholeTicks(best);
		}
		return travel;
	}

	/** True if an earlier book of the same layout is in the same bookcase as book {@code b}. */
	private static boolean sharesBookcase(short[] phys, int b)
	{
		for (int c = 0; c < b; c++)
		{
			if (phys[c] == phys[b])
			{
				return true;
			}
		}
		return false;
	}

	private static double xlog2x(int c)
	{
		return c <= 1 ? 0 : c * log2(c);
	}

	private static double log2(double x)
	{
		return Math.log(x) / Math.log(2);
	}
}
