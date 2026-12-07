package com.fastarceuuslibrary.core.plan;

import com.fastarceuuslibrary.core.Book;
import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.Layout;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.NavGraph;
import com.fastarceuuslibrary.core.solver.HeldKarp;
import com.fastarceuuslibrary.core.solver.RouteCosts;
import com.fastarceuuslibrary.core.solver.Solution;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Turns the player's live state into a concrete route.
 * <p>
 * The solved tables assume you start at a customer. In game you can be anywhere, so the planner runs
 * Held-Karp from the player's actual tile over the missing books and combines those route times with
 * the solved values. When no solution is available yet (still solving), it falls back to the
 * "collect every missing book" heuristic with an optimal visiting order.
 */
public final class Planner
{
	private static final int N = RouteCosts.BOOKS;
	private static final int FULL = (1 << N) - 1;
	private static final int INF = NavGraph.INF;

	private final LibraryGraph graph;
	private final Layout layout;
	private final RouteCosts costs;
	private final Solution solution;

	/** @param solution may be null, in which case a heuristic plan is produced */
	public Planner(LibraryGraph graph, Layout layout, RouteCosts costs, Solution solution)
	{
		this.graph = graph;
		this.layout = layout;
		this.costs = costs;
		this.solution = solution;
	}

	public Plan plan(PlayerState st)
	{
		if (!st.isRequestKnown())
		{
			// Routing to a new customer would be wrong if a request already exists; let the player check first.
			return new Plan(Plan.Reason.UNKNOWN_REQUEST, Collections.emptyList(), Collections.emptyList(), 0, solution != null);
		}
		int s = st.getInventory() & FULL;
		if (st.hasRequest())
		{
			return planFetch(st, st.getRequestCustomer(), st.getRequestBook(), s);
		}
		return planNextCustomer(st, s);
	}

	/** Collect the requested book if it's missing, plus any others worth carrying, then deliver. */
	private Plan planFetch(PlayerState st, int c, int r, int s)
	{
		int missing = FULL & ~s;
		int rb = missing & (1 << r);
		int direct = playerToCustomer(st.getPlayerNode(), c);
		if (direct >= INF)
		{
			direct = 0;
		}
		int[] start = startCosts(st.getPlayerNode(), missing);
		if (start == null)
		{
			start = maskedCopy(costs.fromCustomer(c), missing);
		}
		HeldKarp hk = missing == 0 ? null : new HeldKarp(start, costs.bookToBookMatrix(), costs.getSearchCost(), missing);
		int[] toC = costs.toCustomer(c);

		int bestP;
		if (solution == null)
		{
			bestP = rb == 0 ? 0 : missing;
		}
		else
		{
			double best = Double.MAX_VALUE;
			bestP = rb;
			int comp = missing & ~rb;
			// Sets in increasing order, so a tie goes to delivering now if the book is held, and is
			// broken the same way before and after each pickup.
			int q = 0;
			while (true)
			{
				int p = q | rb;
				double v = (p == 0 ? direct : hk.costThen(p, toC)) + solution.restockValue(c, (s | p) & ~(1 << r));
				if (v < best)
				{
					best = v;
					bestP = p;
				}
				if (q == comp)
				{
					break;
				}
				q = (q - comp) & comp;
			}
		}

		List<Plan.Stop> stops = new ArrayList<>();
		int leg = direct;
		if (bestP != 0)
		{
			for (int b : hk.orderThen(bestP, toC))
			{
				stops.add(searchStop(b));
			}
			leg = hk.costThen(bestP, toC);
		}
		stops.add(deliverStop(c, r));
		Plan.Reason reason = bestP == 0 ? Plan.Reason.DELIVER_HELD : Plan.Reason.FETCH;
		return new Plan(reason, stops, followUp(c, (s | bestP) & ~(1 << r)), leg, solution != null);
	}

	private Plan planNextCustomer(PlayerState st, int s)
	{
		int missing = FULL & ~s;
		int node = st.getPlayerNode();
		int last = st.getLastHelped();

		int[] start = startCosts(node, missing);
		int[] direct = new int[Customer.COUNT];
		for (int e = 0; e < Customer.COUNT; e++)
		{
			direct[e] = playerToCustomer(node, e);
		}
		if (start == null || direct[0] >= INF)
		{
			// Unknown position: pretend we're standing at the last customer helped (or Gracklebone).
			int from = last >= 0 ? last : Customer.GRACKLEBONE.ordinal();
			start = maskedCopy(costs.fromCustomer(from), missing);
			for (int e = 0; e < Customer.COUNT; e++)
			{
				direct[e] = costs.customerToCustomer(from, e);
			}
		}

		if (solution == null)
		{
			int bestE = -1;
			for (int e = 0; e < Customer.COUNT; e++)
			{
				if (e != last && (bestE < 0 || direct[e] < direct[bestE]))
				{
					bestE = e;
				}
			}
			return new Plan(Plan.Reason.NEXT_CUSTOMER, Collections.singletonList(askStop(bestE)),
				Collections.emptyList(), direct[bestE], false);
		}

		HeldKarp hk = missing == 0 ? null : new HeldKarp(start, costs.bookToBookMatrix(), costs.getSearchCost(), missing);
		double best = Double.MAX_VALUE;
		int bestE = -1;
		int bestP = 0;
		for (int e = 0; e < Customer.COUNT; e++)
		{
			if (e == last)
			{
				continue;
			}
			int[] toE = costs.toCustomer(e);
			int p = missing;
			while (true)
			{
				double travel = p == 0 ? direct[e] : hk.costThen(p, toE);
				double v = travel + solution.value(e, s | p);
				if (v < best)
				{
					best = v;
					bestE = e;
					bestP = p;
				}
				if (p == 0)
				{
					break;
				}
				p = (p - 1) & missing;
			}
		}

		List<Plan.Stop> stops = new ArrayList<>();
		int leg = direct[bestE];
		if (bestP != 0)
		{
			int[] toE = costs.toCustomer(bestE);
			for (int b : hk.orderThen(bestP, toE))
			{
				stops.add(searchStop(b));
			}
			leg = hk.costThen(bestP, toE);
		}
		stops.add(askStop(bestE));
		return new Plan(Plan.Reason.NEXT_CUSTOMER, stops, Collections.emptyList(), leg, true);
	}

	/** Predicted restock decision after delivering to {@code c} while holding {@code s0}. */
	private List<Plan.Stop> followUp(int c, int s0)
	{
		List<Plan.Stop> out = new ArrayList<>();
		int e;
		int p;
		if (solution != null)
		{
			e = solution.restockCustomer(c, s0);
			p = solution.restockBooks(c, s0);
		}
		else
		{
			e = -1;
			p = 0;
			for (int k = 0; k < Customer.COUNT; k++)
			{
				if (k != c && (e < 0 || costs.customerToCustomer(c, k) < costs.customerToCustomer(c, e)))
				{
					e = k;
				}
			}
		}
		if (p != 0)
		{
			HeldKarp hk = new HeldKarp(costs.fromCustomer(c), costs.bookToBookMatrix(), costs.getSearchCost(), p);
			for (int b : hk.orderThen(p, costs.toCustomer(e)))
			{
				out.add(searchStop(b));
			}
		}
		out.add(askStop(e));
		return out;
	}

	/** Travel time from the player's tile to each book in {@code mask}; null if the position is unusable. */
	private int[] startCosts(int node, int mask)
	{
		if (node < 0)
		{
			return null;
		}
		int[] start = new int[N];
		for (int b = 0; b < N; b++)
		{
			if ((mask & (1 << b)) == 0)
			{
				start[b] = INF;
				continue;
			}
			start[b] = graph.fieldToSlot(layout.slotOf(b)).distance(node);
			if (start[b] >= INF)
			{
				return null;
			}
		}
		return start;
	}

	private int playerToCustomer(int node, int c)
	{
		return node < 0 ? INF : graph.fieldToCustomer(c).distance(node);
	}

	private static int[] maskedCopy(int[] costs, int mask)
	{
		int[] out = costs.clone();
		for (int b = 0; b < out.length; b++)
		{
			if ((mask & (1 << b)) == 0)
			{
				out[b] = INF;
			}
		}
		return out;
	}

	private Plan.Stop searchStop(int book)
	{
		int slot = layout.slotOf(book);
		return new Plan.Stop(Plan.StopType.SEARCH, Book.byOrdinal(book), slot, null, graph.slotTiles(slot));
	}

	private Plan.Stop deliverStop(int c, int book)
	{
		return new Plan.Stop(Plan.StopType.DELIVER, Book.byOrdinal(book), -1, Customer.byIndex(c), graph.customerTiles(c));
	}

	private Plan.Stop askStop(int c)
	{
		return new Plan.Stop(Plan.StopType.ASK, null, -1, Customer.byIndex(c), graph.customerTiles(c));
	}
}
