package com.fastarceuuslibrary.core.nav;

import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.LibraryData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Library-specific view of the {@link NavGraph}: which tiles you can search each bookcase from,
 * which tiles count as "at" each customer, and cached distance fields toward each of them.
 */
public final class LibraryGraph
{
	/** Distance fields kept per physical bookcase (LRU), enough for one layout; one field is 128 KB. */
	private static final int MAX_CACHED_SLOTS = 16;

	private final NavGraph nav;
	private final int[][] slotTiles = new int[LibraryData.SLOT_COUNT][];
	private final int[][] customerTiles = new int[Customer.COUNT][];
	private final Map<Integer, DistanceField> slotFields = new LinkedHashMap<Integer, DistanceField>(64, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, DistanceField> eldest)
		{
			return size() > MAX_CACHED_SLOTS;
		}
	};
	private final DistanceField[] customerFields = new DistanceField[Customer.COUNT];
	/** Fields toward customers where they were last seen, by the tile they stood on (LRU). */
	private final Map<Integer, DistanceField> aroundFields = new LinkedHashMap<Integer, DistanceField>(16, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, DistanceField> eldest)
		{
			return size() > 8;
		}
	};

	public LibraryGraph(NavGraph nav)
	{
		this.nav = nav;
		CollisionGrid g = nav.getGrid();
		for (int slot = 0; slot < LibraryData.SLOT_COUNT; slot++)
		{
			slotTiles[slot] = interactionTiles(g, LibraryData.x(slot), LibraryData.y(slot), LibraryData.plane(slot));
		}
		for (int c = 0; c < Customer.COUNT; c++)
		{
			Customer customer = Customer.byIndex(c);
			customerTiles[c] = adjacentTiles(g, customer.getSpawnX(), customer.getSpawnY(), 0);
		}
	}

	public static LibraryGraph create(MovementSettings settings)
	{
		return new LibraryGraph(new NavGraph(CollisionGrid.loadLibrary(), Transport.loadLibrary(), settings));
	}

	public NavGraph getNav()
	{
		return nav;
	}

	/** Tiles from which the bookcase in {@code slot} can be searched. */
	public int[] slotTiles(int slot)
	{
		return slotTiles[slot];
	}

	/** Tiles from which the customer can be spoken to (around their spawn point). */
	public int[] customerTiles(int customer)
	{
		return customerTiles[customer];
	}

	public synchronized DistanceField fieldToSlot(int slot)
	{
		int phys = LibraryData.physical(slot);
		DistanceField f = slotFields.get(phys);
		if (f == null)
		{
			f = nav.distancesTo(slotTiles[phys]);
			slotFields.put(phys, f);
		}
		return f;
	}

	public synchronized DistanceField fieldToCustomer(int customer)
	{
		if (customerFields[customer] == null)
		{
			customerFields[customer] = nav.distancesTo(customerTiles[customer]);
		}
		return customerFields[customer];
	}

	/** Tiles from which a customer standing on {@code node} can be spoken to. */
	public int[] tilesAround(int node)
	{
		return adjacentTiles(nav.getGrid(), nav.x(node), nav.y(node), nav.plane(node));
	}

	public synchronized DistanceField fieldAround(int node)
	{
		return aroundFields.computeIfAbsent(node, n -> nav.distancesTo(tilesAround(n)));
	}

	/**
	 * A bookcase occupies its tile; you search it from a cardinal neighbour that is walkable and
	 * not separated from it by a wall.
	 */
	private int[] interactionTiles(CollisionGrid g, int x, int y, int p)
	{
		List<Integer> tiles = new ArrayList<>();
		if (g.isWalkable(x, y + 1, p) && !g.wallN(x, y, p))
		{
			tiles.add(nav.node(x, y + 1, p));
		}
		if (g.isWalkable(x, y - 1, p) && !g.wallN(x, y - 1, p))
		{
			tiles.add(nav.node(x, y - 1, p));
		}
		if (g.isWalkable(x + 1, y, p) && !g.wallE(x, y, p))
		{
			tiles.add(nav.node(x + 1, y, p));
		}
		if (g.isWalkable(x - 1, y, p) && !g.wallE(x - 1, y, p))
		{
			tiles.add(nav.node(x - 1, y, p));
		}
		return tiles.stream().mapToInt(Integer::intValue).toArray();
	}

	private int[] adjacentTiles(CollisionGrid g, int x, int y, int p)
	{
		List<Integer> tiles = new ArrayList<>();
		int[][] offsets = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
		for (int[] o : offsets)
		{
			if (g.isWalkable(x + o[0], y + o[1], p))
			{
				tiles.add(nav.node(x + o[0], y + o[1], p));
			}
		}
		return tiles.stream().mapToInt(Integer::intValue).toArray();
	}
}
