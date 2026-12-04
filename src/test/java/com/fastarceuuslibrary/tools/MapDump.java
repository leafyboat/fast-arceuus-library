package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.nav.CollisionGrid;

/** Prints an ASCII map of each library floor: '#' blocked, '.' walkable, 'B' bookcase slot. */
public class MapDump
{
	public static void main(String[] args)
	{
		CollisionGrid g = CollisionGrid.loadLibrary();
		for (int z = 0; z < 3; z++)
		{
			System.out.println("Plane " + z);
			for (int y = 3835; y >= 3781; y--)
			{
				StringBuilder sb = new StringBuilder(String.format("%d ", y));
				for (int x = 1604; x <= 1662; x++)
				{
					char c = g.isWalkable(x, y, z) ? '.' : '#';
					if (LibraryData.slotAt(x, y, z) >= 0)
					{
						c = g.isWalkable(x, y, z) ? 'b' : 'B';
					}
					sb.append(c);
				}
				System.out.println(sb);
			}
		}
	}
}
