package com.fastarceuuslibrary.tools;

import com.fastarceuuslibrary.core.Customer;
import com.fastarceuuslibrary.core.LibraryData;
import com.fastarceuuslibrary.core.Timing;
import com.fastarceuuslibrary.core.nav.DistanceField;
import com.fastarceuuslibrary.core.nav.LibraryGraph;
import com.fastarceuuslibrary.core.nav.MovementSettings;
import com.fastarceuuslibrary.core.nav.NavGraph;

public class GeometryCheck
{
	public static void main(String[] args)
	{
		for (int agility : new int[]{1, 99})
		{
			LibraryGraph g = LibraryGraph.create(new MovementSettings(true, Timing.STAIRS, Timing.RAILING, agility));
			DistanceField toGrack = g.fieldToCustomer(Customer.GRACKLEBONE.ordinal());
			int zero = 0, multi = 0, unreachable = 0;
			long t0 = System.nanoTime();
			int maxD = 0; int maxSlot = -1;
			int[] perPlaneMax = new int[3];
			for (int s = 0; s < LibraryData.SLOT_COUNT; s++)
			{
				int[] t = g.slotTiles(s);
				if (t.length == 0) { zero++; System.out.println("no tiles: slot " + s + " " + LibraryData.x(s) + "," + LibraryData.y(s) + "," + LibraryData.plane(s)); }
				if (t.length > 1) multi++;
				int d = toGrack.distanceFrom(t);
				if (d >= NavGraph.INF) { unreachable++; System.out.println("unreachable slot " + s + " " + LibraryData.x(s) + "," + LibraryData.y(s) + "," + LibraryData.plane(s)); }
				else { if (d > maxD) { maxD = d; maxSlot = s; } perPlaneMax[LibraryData.plane(s)] = Math.max(perPlaneMax[LibraryData.plane(s)], d); }
				DistanceField f = g.fieldToSlot(s);
			}
			long t1 = System.nanoTime();
			System.out.printf("agility %d: zeroTiles=%d multiTiles=%d unreachable=%d maxDist(slot->Grack)=%d half-ticks (slot %d) perPlaneMax=%s fields in %.1f ms%n",
				agility, zero, multi, unreachable, maxD, maxSlot, java.util.Arrays.toString(perPlaneMax), (t1 - t0) / 1e6);
			// round trip Grack -> slot 170 (middle ring) -> Grack
			int s = 170;
			int there = g.fieldToSlot(s).distanceFrom(g.customerTiles(Customer.GRACKLEBONE.ordinal()));
			int back = toGrack.distanceFrom(g.slotTiles(s));
			System.out.println("  Grack->slot170 " + there + " back " + back);
		}
	}
}
