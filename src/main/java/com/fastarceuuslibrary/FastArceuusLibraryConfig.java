package com.fastarceuuslibrary;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup(FastArceuusLibraryConfig.GROUP)
public interface FastArceuusLibraryConfig extends Config
{
	String GROUP = "fastarceuuslibrary";

	@ConfigSection(
		name = "Display",
		description = "What the route overlay shows",
		position = 0
	)
	String displaySection = "display";

	@ConfigSection(
		name = "Inventory",
		description = "When to read reward books and drink energy potions",
		position = 1
	)
	String inventorySection = "inventory";

	@ConfigSection(
		name = "Movement",
		description = "How you move around the library",
		position = 2
	)
	String movementSection = "movement";

	@ConfigItem(
		keyName = "showPath",
		name = "Show path",
		description = "Draw the walking path to the next stop (and along the rest of the route when Show full route is on)",
		section = displaySection,
		position = 0
	)
	default boolean showPath()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showFullRoute",
		name = "Show full route",
		description = "Show every stop of the current trip, not only the next one (the route is re-planned after every search)",
		section = displaySection,
		position = 1
	)
	default boolean showFullRoute()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showFollowUp",
		name = "Show follow-up",
		description = "With Show full route on, also show what to do after the current delivery (dimmed)",
		section = displaySection,
		position = 2
	)
	default boolean showFollowUp()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showInfoBox",
		name = "Show info box",
		description = "Show the route summary and rates",
		section = displaySection,
		position = 3
	)
	default boolean showInfoBox()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showMinimap",
		name = "Show on minimap",
		description = "Mark route stops on the minimap",
		section = displaySection,
		position = 4
	)
	default boolean showMinimap()
	{
		return true;
	}

	@ConfigItem(
		keyName = "labelAllBooks",
		name = "Label all books",
		description = "Label every bookcase that holds a book once the layout is known",
		section = displaySection,
		position = 5
	)
	default boolean labelAllBooks()
	{
		return false;
	}

	@ConfigItem(
		keyName = "guideSearch",
		name = "Guide the search",
		description = "Before the layout is known, show which bookcase to search next: the one that narrows down the layout most for the walk",
		section = displaySection,
		position = 6
	)
	default boolean guideSearch()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showSearchHints",
		name = "Show search hints",
		description = "Before the layout is known, shade nearby bookcases by how likely they are to hold a book, and mark the ones you have searched",
		section = displaySection,
		position = 7
	)
	default boolean showSearchHints()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "nextColor",
		name = "Next stop colour",
		description = "Colour of the next stop and the path to it",
		section = displaySection,
		position = 8
	)
	default Color nextColor()
	{
		return new Color(0, 255, 128, 220);
	}

	@Alpha
	@ConfigItem(
		keyName = "routeColor",
		name = "Route colour",
		description = "Colour of later stops on the current leg",
		section = displaySection,
		position = 9
	)
	default Color routeColor()
	{
		return new Color(255, 200, 0, 200);
	}

	@Alpha
	@ConfigItem(
		keyName = "followUpColor",
		name = "Follow-up colour",
		description = "Colour of stops planned after the current delivery",
		section = displaySection,
		position = 10
	)
	default Color followUpColor()
	{
		return new Color(160, 160, 255, 140);
	}

	@Alpha
	@ConfigItem(
		keyName = "hintColor",
		name = "Search hint colour",
		description = "Bookcases worth searching while the layout is still unknown. The most likely ones are drawn brightest",
		section = displaySection,
		position = 11
	)
	default Color hintColor()
	{
		return new Color(255, 220, 0, 255);
	}

	@Alpha
	@ConfigItem(
		keyName = "searchedColor",
		name = "Searched colour",
		description = "Bookcases you've already searched since the books last moved",
		section = displaySection,
		position = 12
	)
	default Color searchedColor()
	{
		return new Color(255, 90, 90, 200);
	}

	@ConfigItem(
		keyName = "highlightRewardBooks",
		name = "Highlight reward books",
		description = "Outline your Books of Arcane Knowledge while you're out fetching books, so you read them as you run, and when you need the space",
		section = inventorySection,
		position = 0
	)
	default boolean highlightRewardBooks()
	{
		return true;
	}

	@ConfigItem(
		keyName = "highlightPotions",
		name = "Highlight energy potions",
		description = "Outline the stamina, super energy or energy potion to drink when your run energy is low",
		section = inventorySection,
		position = 1
	)
	default boolean highlightPotions()
	{
		return true;
	}

	@Range(min = 1, max = 99)
	@ConfigItem(
		keyName = "drinkBelow",
		name = "Drink below (%)",
		description = "Outline a potion when run energy drops below this. Drinking late wastes nothing, as long as you don't run out",
		section = inventorySection,
		position = 2
	)
	default int drinkBelow()
	{
		return 30;
	}

	@Alpha
	@ConfigItem(
		keyName = "inventoryHighlightColor",
		name = "Highlight colour",
		description = "Colour of the outline around reward books and potions",
		section = inventorySection,
		position = 3
	)
	default Color inventoryHighlightColor()
	{
		return new Color(0, 255, 0, 255);
	}

	@ConfigItem(
		keyName = "useRailings",
		name = "Use railing shortcuts",
		description = "Allow the Agility railing jump-downs (52 middle floor, 62 top floor) if your Agility level is high enough",
		section = movementSection,
		position = 0
	)
	default boolean useRailings()
	{
		return true;
	}

	@ConfigItem(
		keyName = "running",
		name = "Assume running",
		description = "Plan for running (2 tiles per tick). Turn off if you walk.",
		section = movementSection,
		position = 1
	)
	default boolean running()
	{
		return true;
	}
}
