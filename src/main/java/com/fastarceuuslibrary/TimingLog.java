package com.fastarceuuslibrary;

import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.util.Text;

/**
 * A tick-stamped record of the player's moves, clicks and messages in the library, for measuring how
 * long searches, stairs, railing jumps and dialogue really take (tools/TickTimings reads it). Only
 * written when debug logging is on, as with {@code ./gradlew run}, so normal use pays nothing.
 * <p>
 * It records what the client already shows the player and nothing else. The player's own name is
 * replaced with "Player", and clicks on other players aren't recorded.
 */
@Slf4j
@Singleton
class TimingLog
{
	/** Every line starts with this, then {@code t=<tick> <kind> <details>}. */
	static final String PREFIX = "FAL timing";

	private final Client client;
	private WorldPoint lastPos;
	private int lastAnimation = Integer.MIN_VALUE;

	@Inject
	TimingLog(Client client)
	{
		this.client = client;
	}

	static boolean enabled()
	{
		return log.isDebugEnabled();
	}

	/** Call on each game tick in the library: logs the tile and animation when they change. */
	void tick(Player player)
	{
		if (!enabled())
		{
			return;
		}
		WorldPoint pos = player.getWorldLocation();
		if (!pos.equals(lastPos))
		{
			lastPos = pos;
			write("pos", pos.getX() + " " + pos.getY() + " " + pos.getPlane());
		}
		int animation = player.getAnimation();
		if (animation != lastAnimation)
		{
			lastAnimation = animation;
			write("anim", Integer.toString(animation));
		}
	}

	/** Clicks on the ground, objects, NPCs and inventory items. The tick is the one the click follows. */
	void click(MenuOptionClicked e)
	{
		if (!enabled())
		{
			return;
		}
		MenuAction a = e.getMenuAction();
		boolean recorded = a == MenuAction.WALK || a.name().startsWith("GAME_OBJECT_")
			|| a.name().startsWith("NPC_") || a == MenuAction.CC_OP || a == MenuAction.CC_OP_LOW_PRIORITY;
		if (recorded)
		{
			write("click", Text.removeTags(e.getMenuOption()) + "|" + Text.removeTags(e.getMenuTarget()) + "|" + e.getId());
		}
	}

	void chat(ChatMessage e)
	{
		if (!enabled())
		{
			return;
		}
		ChatMessageType type = e.getType();
		if (type != ChatMessageType.DIALOG && type != ChatMessageType.MESBOX && type != ChatMessageType.GAMEMESSAGE
			&& type != ChatMessageType.SPAM)
		{
			return;
		}
		String text = Text.removeTags(e.getMessage()).replace('\u00A0', ' ');
		int bar = text.indexOf('|');
		Player me = client.getLocalPlayer();
		if (type == ChatMessageType.DIALOG && bar >= 0 && me != null && me.getName() != null
			&& Text.sanitize(me.getName()).equalsIgnoreCase(text.substring(0, bar)))
		{
			// Names come with non-breaking spaces; the dialogue speaker doesn't.
			text = "Player" + text.substring(bar);
		}
		write("msg", type + "|" + text);
	}

	void reset()
	{
		lastPos = null;
		lastAnimation = Integer.MIN_VALUE;
	}

	private void write(String kind, String details)
	{
		log.debug("{} t={} {} {}", PREFIX, client.getTickCount(), kind, details);
	}
}
