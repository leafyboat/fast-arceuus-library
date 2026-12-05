package com.fastarceuuslibrary;

import com.fastarceuuslibrary.core.LibraryData;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.Text;

/**
 * Developer-only companion plugin, loaded by {@code ./gradlew run -Ptiming} and never shipped: a tick-stamped
 * debug log of the player's moves, clicks and messages in the library, which {@code tools/TickTimings}
 * reads to measure how long searches, stairs, railing jumps and dialogue take.
 * <p>
 * It records only what the client shows the player. The player's own name becomes "Player", and
 * clicks on other players aren't recorded.
 */
@Slf4j
@PluginDescriptor(
	name = "Fast Arceuus Library timing log",
	description = "Developer tool: tick-stamped log of moves, clicks and messages in the library",
	developerPlugin = true
)
public class TimingLogPlugin extends Plugin
{
	/** Every line starts with this, then {@code t=<tick> <kind> <details>}. */
	static final String PREFIX = "FAL timing";

	@Inject
	private Client client;

	private boolean inLibrary;
	private WorldPoint lastPos;
	private int lastAnimation = Integer.MIN_VALUE;

	@Override
	protected void shutDown()
	{
		inLibrary = false;
		reset();
	}

	/** Logs the tile and animation when they change. */
	@Subscribe
	public void onGameTick(GameTick tick)
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint pos = player.getWorldLocation();
		inLibrary = pos.getRegionID() == LibraryData.REGION_ID && pos.getPlane() <= 2;
		if (!inLibrary)
		{
			reset();
			return;
		}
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
	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		MenuAction a = e.getMenuAction();
		boolean recorded = a == MenuAction.WALK || a.name().startsWith("GAME_OBJECT_")
			|| a.name().startsWith("NPC_") || a == MenuAction.CC_OP || a == MenuAction.CC_OP_LOW_PRIORITY;
		if (inLibrary && recorded)
		{
			write("click", Text.removeTags(e.getMenuOption()) + "|" + Text.removeTags(e.getMenuTarget()) + "|" + e.getId());
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		ChatMessageType type = e.getType();
		if (!inLibrary || type != ChatMessageType.DIALOG && type != ChatMessageType.MESBOX
			&& type != ChatMessageType.GAMEMESSAGE && type != ChatMessageType.SPAM)
		{
			return;
		}
		String text = Text.removeTags(e.getMessage()).replace(' ', ' ');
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

	private void reset()
	{
		lastPos = null;
		lastAnimation = Integer.MIN_VALUE;
	}

	private void write(String kind, String details)
	{
		log.debug("{} t={} {} {}", PREFIX, client.getTickCount(), kind, details);
	}
}
