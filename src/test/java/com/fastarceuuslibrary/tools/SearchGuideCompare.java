package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.LayoutTracker;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.SearchGuide;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.nav.NavGraph;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Simulates finding the layout from scratch with different rules for which bookcase to search next,
 * and reports the time until the layout is known. Args: layout stride (1 = all 1765 layouts).
 */
public class SearchGuideCompare
{
	static final int SEARCH = 2 * Timing.SEARCH; // half-ticks per search

	enum Rule
	{
		NEAREST, FIND_RATE, SWEEP, INFO_RATE, ROLLOUT
	}

	static LibraryGraph g;
	static int[] tiles; // every tile we can stand on: search tiles and start tiles
	static Map<Integer, Integer> tileIndex = new HashMap<>();
	static int[][] dist; // [from tile index][to tile index]

	public static void main(String[] a)
	{
		int stride = Integer.parseInt(a[0]);
		g = LibraryGraph.create(MovementSettings.defaults());
		NavGraph nav = g.getNav();

		List<Integer> starts = new ArrayList<>();
		List<String> startNames = new ArrayList<>();
		for (int c = 0; c < Customer.COUNT; c++)
		{
			starts.add(g.customerTiles(c)[0]);
			startNames.add(Customer.byIndex(c).getDisplayName());
		}
		for (int slot : new int[]{10, 60, 100, 150, 200, 240, 290, 340})
		{
			starts.add(g.slotTiles(slot)[0]);
			startNames.add("slot " + slot + " (floor " + LibraryData.plane(slot) + ")");
		}

		List<Integer> all = new ArrayList<>(starts);
		for (int p = 0; p < LibraryData.SLOT_COUNT; p++)
		{
			if (LibraryData.physical(p) == p)
			{
				for (int t : g.slotTiles(p))
				{
					all.add(t);
				}
			}
		}
		tiles = all.stream().distinct().mapToInt(Integer::intValue).toArray();
		for (int i = 0; i < tiles.length; i++)
		{
			tileIndex.put(tiles[i], i);
		}
		dist = new int[tiles.length][];
		IntStream.range(0, tiles.length).parallel().forEach(i ->
		{
			int[] d = nav.distancesFrom(tiles[i]);
			int[] row = new int[tiles.length];
			for (int j = 0; j < tiles.length; j++)
			{
				row[j] = d[tiles[j]];
			}
			dist[i] = row;
		});

		int layouts = (LibraryData.LAYOUT_COUNT + stride - 1) / stride;
		System.out.printf(Locale.ROOT, "%d layouts x %d starts, search = %d ticks%n",
			layouts, starts.size(), SEARCH / 2);
		for (Rule rule : Rule.values())
		{
			double[] ticks = new double[layouts * starts.size()];
			double[] searches = new double[layouts * starts.size()];
			double[] first = new double[layouts * starts.size()];
			double[] firstN = new double[layouts * starts.size()];
			IntStream.range(0, layouts).parallel().forEach(li ->
			{
				Layout truth = Layout.byId(li * stride);
				for (int si = 0; si < starts.size(); si++)
				{
					int[] r = run(rule, truth, tileIndex.get(starts.get(si)));
					ticks[li * starts.size() + si] = r[0] / 2.0;
					searches[li * starts.size() + si] = r[1];
					first[li * starts.size() + si] = r[2] / 2.0;
					firstN[li * starts.size() + si] = r[3];
				}
			});
			double[] sorted = ticks.clone();
			Arrays.sort(sorted);
			System.out.printf(Locale.ROOT, "%-10s mean %6.1f ticks (%5.1f s)  median %5.1f  p90 %6.1f  searches %5.1f  first find %5.1f ticks / %4.1f searches%n",
				rule, mean(ticks), mean(ticks) * 0.6, sorted[sorted.length / 2], sorted[sorted.length * 9 / 10], mean(searches), mean(first), mean(firstN));
		}
	}

	/** Returns {half-ticks, searches} until the tracker knows the layout. */
	static int[] run(Rule rule, Layout truth, int cur)
	{
		LayoutTracker tracker = new LayoutTracker();
		int time = 0;
		int searches = 0;
		boolean found = false;
		int sweepNext = -1;
		int firstFindTime = -1, firstFindSearches = -1;
		while (tracker.solved() == null && searches < 400)
		{
			int[] travel = new int[LibraryData.SLOT_COUNT];
			int[] arrive = new int[LibraryData.SLOT_COUNT];
			for (int p = 0; p < LibraryData.SLOT_COUNT; p++)
			{
				travel[p] = NavGraph.INF;
				for (int t : g.slotTiles(LibraryData.physical(p)))
				{
					int d = dist[cur][tileIndex.get(t)];
					if (d < travel[p])
					{
						travel[p] = d;
						arrive[p] = tileIndex.get(t);
					}
				}
			}
			BitSet cand = tracker.candidates();
			int pick;
			if (rule == Rule.ROLLOUT && cand.cardinality() <= ROLLOUT_MAX)
			{
				pick = rollout(cand, tracker.searchedBookcases(), cur, travel, arrive);
			}
			else if (rule == Rule.INFO_RATE || rule == Rule.ROLLOUT || (rule == Rule.SWEEP && found))
			{
				SearchGuide.Pick pk = SearchGuide.next(cand, tracker.searchedBookcases(), travel, SEARCH);
				pick = pk == null ? -1 : pk.getSlot();
			}
			else
			{
				SearchGuide.Forecast fc = SearchGuide.forecast(cand);
				int[] hits = fc.getHits();
				int[] searchedNow = tracker.searchedBookcases();
				pick = -1;
				double best = Double.NEGATIVE_INFINITY;
				if (rule == Rule.SWEEP && sweepNext >= 0)
				{
					// Carry on along the bookcase index order from the last search.
					for (int k = 0; k < LibraryData.SLOT_COUNT && pick < 0; k++)
					{
						int p = (sweepNext + k) % LibraryData.SLOT_COUNT;
						if (LibraryData.physical(p) == p && hits[p] > 0 && searchedNow[p] == LayoutTracker.UNSEARCHED && travel[p] < NavGraph.INF)
						{
							pick = p;
						}
					}
				}
				for (int p = 0; pick < 0 || rule != Rule.SWEEP ? p < LibraryData.SLOT_COUNT : false; p++)
				{
					if (LibraryData.physical(p) != p || fc.getBits()[p] <= 1e-9 || searchedNow[p] != LayoutTracker.UNSEARCHED || travel[p] >= NavGraph.INF)
					{
						continue;
					}
					double score = rule == Rule.FIND_RATE ? (double) hits[p] / (travel[p] + SEARCH) : -travel[p] + hits[p] * 1e-6;
					if (score > best)
					{
						best = score;
						pick = p;
					}
				}
			}
			if (pick < 0)
			{
				break;
			}
			time += travel[pick] + SEARCH;
			searches++;
			cur = arrive[pick];
			int placed = truth.booksAt(pick) & Book.ALL_REQUESTABLE;
			Book book = placed == 0 ? null : Book.byOrdinal(Integer.numberOfTrailingZeros(placed));
			tracker.observe(pick, book);
			if (book != null)
			{
				if (!found)
				{
					firstFindTime = time;
					firstFindSearches = searches;
				}
				found = true;
			}
			sweepNext = pick + 1;
		}
		if (tracker.solved() != null && !tracker.solved().sameRequestablePlacement(truth))
		{
			throw new IllegalStateException("wrong layout");
		}
		return new int[]{time, searches, firstFindTime, firstFindSearches};
	}

	static final int ROLLOUT_MAX = Integer.getInteger("rolloutMax", 40);
	static final int ROLLOUT_K = Integer.getInteger("rolloutK", 6);

	/** Tries the best few greedy picks and keeps the one whose greedy continuation finishes soonest on average. */
	static int rollout(BitSet cand, int[] searched, int cur, int[] travel, int[] arrive)
	{
		SearchGuide.Forecast f = SearchGuide.forecast(cand);
		Integer[] order = IntStream.range(0, LibraryData.SLOT_COUNT)
			.filter(p -> LibraryData.physical(p) == p && searched[p] == LayoutTracker.UNSEARCHED && f.getBits()[p] > 1e-9 && travel[p] < NavGraph.INF)
			.boxed().toArray(Integer[]::new);
		Arrays.sort(order, (x, y) -> Double.compare(f.getBits()[y] / (travel[y] + SEARCH), f.getBits()[x] / (travel[x] + SEARCH)));
		int best = -1;
		double bestCost = Double.MAX_VALUE;
		for (int i = 0; i < Math.min(ROLLOUT_K, order.length); i++)
		{
			int p = order[i];
			double total = 0;
			int n = 0;
			for (int id = cand.nextSetBit(0); id >= 0; id = cand.nextSetBit(id + 1))
			{
				total += travel[p] + SEARCH + finishGreedy(Layout.byId(id), cand, searched.clone(), p, arrive[p]);
				n++;
			}
			if (total / n < bestCost)
			{
				bestCost = total / n;
				best = p;
			}
		}
		return best;
	}

	/** Half-ticks for the greedy rule to finish after searching {@code p} when the truth is {@code truth}. */
	static int finishGreedy(Layout truth, BitSet cand, int[] searched, int p, int cur)
	{
		BitSet c = (BitSet) cand.clone();
		int time = 0;
		for (int step = 0; step < 50; step++)
		{
			int placed = truth.booksAt(p) & Book.ALL_REQUESTABLE;
			int found = placed == 0 ? -1 : Integer.numberOfTrailingZeros(placed);
			for (int id = c.nextSetBit(0); id >= 0; id = c.nextSetBit(id + 1))
			{
				int there = Layout.byId(id).booksAt(p) & Book.ALL_REQUESTABLE;
				if (found < 0 ? there != 0 : (there & (1 << found)) == 0)
				{
					c.clear(id);
				}
			}
			searched[p] = found < 0 ? LayoutTracker.EMPTY : found;
			if (solved(c))
			{
				return time;
			}
			int[] travel = new int[LibraryData.SLOT_COUNT];
			int[] arrive = new int[LibraryData.SLOT_COUNT];
			fillTravel(cur, travel, arrive);
			SearchGuide.Pick pk = SearchGuide.next(c, searched, travel, SEARCH);
			if (pk == null)
			{
				return time;
			}
			p = pk.getSlot();
			time += travel[p] + SEARCH;
			cur = arrive[p];
		}
		return time;
	}

	static boolean solved(BitSet c)
	{
		int first = c.nextSetBit(0);
		Layout l = Layout.byId(first);
		for (int id = c.nextSetBit(first + 1); id >= 0; id = c.nextSetBit(id + 1))
		{
			if (!l.sameRequestablePlacement(Layout.byId(id)))
			{
				return false;
			}
		}
		return true;
	}

	static void fillTravel(int cur, int[] travel, int[] arrive)
	{
		for (int p = 0; p < LibraryData.SLOT_COUNT; p++)
		{
			travel[p] = NavGraph.INF;
			for (int t : g.slotTiles(LibraryData.physical(p)))
			{
				int d = dist[cur][tileIndex.get(t)];
				if (d < travel[p])
				{
					travel[p] = d;
					arrive[p] = tileIndex.get(t);
				}
			}
		}
	}

	static double mean(double[] v)
	{
		double s = 0;
		for (double x : v)
		{
			s += x;
		}
		return s / v.length;
	}
}
