package com.fastarceuuslibrary.core.nav;

import com.fastarceuuslibrary.core.LibraryData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.BitSet;

/**
 * Movement flags for the library's map region (region 25_59, all planes).
 * <p>
 * The data file is one region from the Shortest Path plugin's collision map (BSD 2-Clause).
 * Each tile has four bits: north edge open, east edge open, wall on north edge, wall on east edge.
 * Bit index = {@code ((plane * 64 + localY) * 64 + localX) * 4 + flag}.
 */
public final class CollisionGrid
{
	public static final int SIZE = 64;
	public static final int PLANES = 4;

	private static final int FLAG_NORTH = 0;
	private static final int FLAG_EAST = 1;
	private static final int FLAG_WALL_NORTH = 2;
	private static final int FLAG_WALL_EAST = 3;
	private static final int FLAG_COUNT = 4;

	private final BitSet bits;
	private final int baseX;
	private final int baseY;

	public CollisionGrid(byte[] data, int baseX, int baseY)
	{
		this.bits = BitSet.valueOf(data);
		this.baseX = baseX;
		this.baseY = baseY;
	}

	public static CollisionGrid loadLibrary()
	{
		try (InputStream in = CollisionGrid.class.getResourceAsStream("/com/fastarceuuslibrary/collision_25_59.bin"))
		{
			if (in == null)
			{
				throw new IllegalStateException("collision_25_59.bin resource missing");
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			while ((n = in.read(buf)) > 0)
			{
				out.write(buf, 0, n);
			}
			return new CollisionGrid(out.toByteArray(), LibraryData.REGION_BASE_X, LibraryData.REGION_BASE_Y);
		}
		catch (IOException e)
		{
			throw new IllegalStateException("Unable to read collision data", e);
		}
	}

	public int getBaseX()
	{
		return baseX;
	}

	public int getBaseY()
	{
		return baseY;
	}

	public boolean contains(int x, int y, int plane)
	{
		int lx = x - baseX;
		int ly = y - baseY;
		return lx >= 0 && lx < SIZE && ly >= 0 && ly < SIZE && plane >= 0 && plane < PLANES;
	}

	private boolean get(int x, int y, int plane, int flag)
	{
		if (!contains(x, y, plane))
		{
			return false;
		}
		int lx = x - baseX;
		int ly = y - baseY;
		return bits.get(((plane * SIZE + ly) * SIZE + lx) * FLAG_COUNT + flag);
	}

	/** Can move from (x, y) to (x, y + 1). */
	public boolean n(int x, int y, int plane)
	{
		return get(x, y, plane, FLAG_NORTH);
	}

	/** Can move from (x, y) to (x + 1, y). */
	public boolean e(int x, int y, int plane)
	{
		return get(x, y, plane, FLAG_EAST);
	}

	public boolean s(int x, int y, int plane)
	{
		return n(x, y - 1, plane);
	}

	public boolean w(int x, int y, int plane)
	{
		return e(x - 1, y, plane);
	}

	public boolean ne(int x, int y, int plane)
	{
		return n(x, y, plane) && e(x, y + 1, plane) && e(x, y, plane) && n(x + 1, y, plane);
	}

	public boolean nw(int x, int y, int plane)
	{
		return n(x, y, plane) && w(x, y + 1, plane) && w(x, y, plane) && n(x - 1, y, plane);
	}

	public boolean se(int x, int y, int plane)
	{
		return s(x, y, plane) && e(x, y - 1, plane) && e(x, y, plane) && s(x + 1, y, plane);
	}

	public boolean sw(int x, int y, int plane)
	{
		return s(x, y, plane) && w(x, y - 1, plane) && w(x, y, plane) && s(x - 1, y, plane);
	}

	/** A wall (not just an object footprint) sits on the north edge of (x, y). */
	public boolean wallN(int x, int y, int plane)
	{
		return get(x, y, plane, FLAG_WALL_NORTH);
	}

	/** A wall (not just an object footprint) sits on the east edge of (x, y). */
	public boolean wallE(int x, int y, int plane)
	{
		return get(x, y, plane, FLAG_WALL_EAST);
	}

	public boolean isWalkable(int x, int y, int plane)
	{
		return n(x, y, plane) || s(x, y, plane) || e(x, y, plane) || w(x, y, plane);
	}
}
