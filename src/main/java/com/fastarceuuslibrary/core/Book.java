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
	RADAS_CENSUS(ItemID.ARCEUUS_LIBRARY_CENSUSRADA, "Census of King Rada III, by Matthias Vorseth.", "Rada's Census", "Census"),
	RICKTORS_DIARY_7(ItemID.ARCEUUS_LIBRARY_DIARYRICKTOR7, "Diary of Steklan Ricktor, volume 7.", "Ricktor's Diary 7", "Ricktor"),
	EATHRAM_RADA_EXTRACT(ItemID.ARCEUUS_LIBRARY_EATHRAMRADA, "An extract from Eathram & Rada, by Anonymous.", "Eathram & Rada extract", "Eathram"),
	KILLING_OF_A_KING(ItemID.ARCEUUS_LIBRARY_KILLINGKING, "Killing of a King, by Griselle.", "Killing of a King", "Killing"),
	HOSIDIUS_LETTER(ItemID.ARCEUUS_LIBRARY_HOSIDIUSLETTER, "A letter from Lord Hosidius to the Council of Elders.", "Hosidius Letter", "Hosidius"),
	WINTERTODT_PARABLE(ItemID.ARCEUUS_LIBRARY_WINTERTODTPARABLE, "The Parable of the Wintertodt, by Anonymous.", "Wintertodt Parable", "Wintertodt"),
	TWILL_ACCORD(ItemID.ARCEUUS_LIBRARY_TWILLACCORD, "The Royal Accord of Twill.", "Twill Accord", "Twill"),
	BYRNES_CORONATION_SPEECH(ItemID.ARCEUUS_LIBRARY_BYRNESPEECH, "Speech of King Byrne I, on the occasion of his coronation.", "Byrnes Coronation Speech", "Byrne"),
	IDEOLOGY_OF_DARKNESS(ItemID.ARCEUUS_LIBRARY_IDEOLOGYDARKNESS, "The Ideology of Darkness, by Philophaire.", "The Ideology of Darkness", "Ideology"),
	RADAS_JOURNEY(ItemID.ARCEUUS_LIBRARY_RADAJOURNEY, "The Journey of Rada, by Griselle.", "Rada's Journey", "Journey"),
	TRANSVERGENCE_THEORY(ItemID.ARCEUUS_LIBRARY_TRANSVERGENCETHEORY, "The Theory of Transvergence, by Amon Ducot.", "Transvergence Theory", "Transvergence"),
	TRISTESSAS_TRAGEDY(ItemID.ARCEUUS_LIBRARY_TRISTESSATRAGEDY, "The Tragedy of Tristessa.", "Tristessa's Tragedy", "Tristessa"),
	TREACHERY_OF_ROYALTY(ItemID.ARCEUUS_LIBRARY_TREACHERYROYALTY, "The Treachery of Royalty, by Professor Answith.", "The Treachery of Royalty", "Treachery"),
	TRANSPORTATION_INCANTATIONS(ItemID.ARCEUUS_LIBRARY_TELEPORTUNLOCK, "Transportation Incantations, by Amon Ducot.", "Transportation Incantations", "Transport"),
	SOUL_JOURNEY(ItemID.ARCEUUS_LIBRARY_SOULBEARERBOOK, "The Journey of Souls, by Aretha.", "Soul Journey", "Soul"),
	VARLAMORE_ENVOY(ItemID.HOSIDIUSQUEST_BOOK, "The Envoy to Varlamore, by Deryk Paulson.", "Varlamore Envoy", "Envoy");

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
			BY_NAME.put(normalize(b.title), b);
			BY_NAME.put(normalize(b.displayName), b);
		}
	}

	@Getter
	private final int itemId;

	/** Full title as customers say it in dialogue, e.g. "The Royal Accord of Twill." */
	@Getter
	private final String title;

	/** Common name, as in the item name and RuneLite's Kourend Library plugin. */
	@Getter
	private final String displayName;

	/** Short label used in overlays. */
	@Getter
	private final String shortName;

	Book(int itemId, String title, String displayName, String shortName)
	{
		this.itemId = itemId;
		this.title = title;
		this.displayName = displayName;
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

	/** Book with this full title or common name, ignoring case, spacing and trailing punctuation; or null. */
	public static Book byName(String name)
	{
		return name == null ? null : BY_NAME.get(normalize(name));
	}

	/**
	 * The book whose full title appears anywhere in plain dialogue text, or null. Matching ignores case,
	 * spacing and the title's trailing full stop, so it doesn't depend on how the game quotes or
	 * colours the title.
	 */
	public static Book findTitleIn(String plainText)
	{
		if (plainText == null)
		{
			return null;
		}
		String text = normalize(plainText);
		Book best = null;
		for (Book b : VALUES)
		{
			String t = normalize(b.title);
			if (text.contains(t) && (best == null || t.length() > normalize(best.title).length()))
			{
				best = b;
			}
		}
		return best;
	}

	static String normalize(String s)
	{
		String t = s.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").trim();
		while (!t.isEmpty() && ".!?'\"".indexOf(t.charAt(t.length() - 1)) >= 0)
		{
			t = t.substring(0, t.length() - 1).trim();
		}
		return t;
	}
}
