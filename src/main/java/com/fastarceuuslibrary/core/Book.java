package com.fastarceuuslibrary.core;

import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import net.runelite.api.gameval.ItemID;

/**
 * Books that live in the library's bookcases.
 * <p>
 * The first {@link #REQUESTABLE_COUNT} constants are the books customers ask for; their ordinals
 * double as bit positions in inventory masks. Varlamore Envoy is a quest book that customers never
 * request, so the route solver ignores it.
 */
public enum Book
{
	RADAS_CENSUS(ItemID.ARCEUUS_LIBRARY_CENSUSRADA, "Rada's Census", "Census"),
	RICKTORS_DIARY_7(ItemID.ARCEUUS_LIBRARY_DIARYRICKTOR7, "Ricktor's Diary 7", "Ricktor"),
	EATHRAM_RADA_EXTRACT(ItemID.ARCEUUS_LIBRARY_EATHRAMRADA, "Eathram & Rada extract", "Eathram"),
	KILLING_OF_A_KING(ItemID.ARCEUUS_LIBRARY_KILLINGKING, "Killing of a King", "Killing"),
	HOSIDIUS_LETTER(ItemID.ARCEUUS_LIBRARY_HOSIDIUSLETTER, "Hosidius Letter", "Hosidius"),
	WINTERTODT_PARABLE(ItemID.ARCEUUS_LIBRARY_WINTERTODTPARABLE, "Wintertodt Parable", "Wintertodt"),
	TWILL_ACCORD(ItemID.ARCEUUS_LIBRARY_TWILLACCORD, "Twill Accord", "Twill"),
	BYRNES_CORONATION_SPEECH(ItemID.ARCEUUS_LIBRARY_BYRNESPEECH, "Byrnes Coronation Speech", "Byrne"),
	IDEOLOGY_OF_DARKNESS(ItemID.ARCEUUS_LIBRARY_IDEOLOGYDARKNESS, "The Ideology of Darkness", "Ideology"),
	RADAS_JOURNEY(ItemID.ARCEUUS_LIBRARY_RADAJOURNEY, "Rada's Journey", "Journey"),
	TRANSVERGENCE_THEORY(ItemID.ARCEUUS_LIBRARY_TRANSVERGENCETHEORY, "Transvergence Theory", "Transvergence"),
	TRISTESSAS_TRAGEDY(ItemID.ARCEUUS_LIBRARY_TRISTESSATRAGEDY, "Tristessa's Tragedy", "Tristessa"),
	TREACHERY_OF_ROYALTY(ItemID.ARCEUUS_LIBRARY_TREACHERYROYALTY, "The Treachery of Royalty", "Treachery"),
	TRANSPORTATION_INCANTATIONS(ItemID.ARCEUUS_LIBRARY_TELEPORTUNLOCK, "Transportation Incantations", "Transport"),
	SOUL_JOURNEY(ItemID.ARCEUUS_LIBRARY_SOULBEARERBOOK, "Soul Journey", "Soul"),
	VARLAMORE_ENVOY(ItemID.HOSIDIUSQUEST_BOOK, "Varlamore Envoy", "Envoy");

	/** Number of books a customer can request (all but Varlamore Envoy). */
	public static final int REQUESTABLE_COUNT = 15;

	/** Mask with a bit set for every requestable book. */
	public static final int ALL_REQUESTABLE = (1 << REQUESTABLE_COUNT) - 1;

	private static final Book[] VALUES = values();
	private static final Map<Integer, Book> BY_ITEM = new HashMap<>();
	private static final Map<String, Book> BY_NAME = new HashMap<>();

	static
	{
		for (Book b : VALUES)
		{
			BY_ITEM.put(b.itemId, b);
			BY_NAME.put(b.dialogName, b);
		}
	}

	@Getter
	private final int itemId;

	/** Name as it appears in customer dialogue. */
	@Getter
	private final String dialogName;

	/** Short label used in overlays. */
	@Getter
	private final String shortName;

	Book(int itemId, String dialogName, String shortName)
	{
		this.itemId = itemId;
		this.dialogName = dialogName;
		this.shortName = shortName;
	}

	public boolean isRequestable()
	{
		return ordinal() < REQUESTABLE_COUNT;
	}

	public int bit()
	{
		return 1 << ordinal();
	}

	public static Book byOrdinal(int ordinal)
	{
		return VALUES[ordinal];
	}

	public static Book byItemId(int itemId)
	{
		return BY_ITEM.get(itemId);
	}

	public static Book byDialogName(String name)
	{
		return BY_NAME.get(name);
	}
}
