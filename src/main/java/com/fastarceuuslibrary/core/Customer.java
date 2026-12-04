package com.fastarceuuslibrary.core;

import lombok.Getter;

/** The three library customers who request books. All stand in the ground-floor central hall. */
public enum Customer
{
	VILLIA(7047, "Villia", 1627, 3815),
	GRACKLEBONE(7048, "Professor Gracklebone", 1627, 3801),
	SAM(7049, "Sam", 1640, 3802);

	public static final int COUNT = 3;
	private static final Customer[] VALUES = values();

	/** NPC id; also the model id of the customer's chat head. */
	@Getter
	private final int npcId;
	@Getter
	private final String displayName;
	@Getter
	private final int spawnX;
	@Getter
	private final int spawnY;

	Customer(int npcId, String displayName, int spawnX, int spawnY)
	{
		this.npcId = npcId;
		this.displayName = displayName;
		this.spawnX = spawnX;
		this.spawnY = spawnY;
	}

	public static Customer byIndex(int index)
	{
		return VALUES[index];
	}

	public static Customer byNpcId(int npcId)
	{
		for (Customer c : VALUES)
		{
			if (c.npcId == npcId)
			{
				return c;
			}
		}
		return null;
	}
}
