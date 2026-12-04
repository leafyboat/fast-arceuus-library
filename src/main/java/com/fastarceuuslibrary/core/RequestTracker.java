package com.fastarceuuslibrary.core;

import lombok.Getter;

/**
 * What the player's current book request is, worked out from customer dialogue.
 * <p>
 * The game exposes no variable for the active request, so the only evidence is what customers say.
 * A request can predate what we've seen (made before the plugin started, or on another client), so the
 * state can be <em>unknown</em>. In that case {@link #getUnknownFrom()} holds the customers who might
 * have given it, and the planner asks the player to talk to one of them instead of guessing.
 * <ul>
 * <li>A request or reminder line names the book: the request becomes known.</li>
 * <li>A thank-you on delivery: no request, and that customer becomes the last one helped.</li>
 * <li>"You're helping someone else": there is a request, from one of the other two customers.</li>
 * <li>"Thanks for finding my book": that customer was helped last and isn't waiting on a book.</li>
 * </ul>
 */
public final class RequestTracker
{
	public static final int ALL_CUSTOMERS = (1 << Customer.COUNT) - 1;

	/** What a customer dialogue line tells us. */
	public enum Line
	{
		/** Names a book: a new request, or a reminder of the active one. */
		REQUEST,
		/** Thanks on receiving the requested book. */
		DELIVERED,
		/** The player is helping a different customer. */
		BUSY_ELSEWHERE,
		/** This customer was helped most recently and has nothing to ask yet. */
		ALREADY_HELPED,
		OTHER
	}

	private static final String[] DELIVERED_PHRASES = {
		"you can have this other book",
		"please accept a token of my thanks",
		"thanks, i'll get on with reading it",
	};
	private static final String[] BUSY_PHRASES = {
		"currently assisting another customer",
		"helping someone else",
	};
	private static final String[] ALREADY_HELPED_PHRASES = {
		"for finding my book",
		"for finding the book",
	};

	@Getter
	private Customer requestCustomer;
	@Getter
	private Book requestBook;
	@Getter
	private Customer lastHelped;
	/** Customers who may have given a request we haven't seen; 0 when the request state is known. */
	@Getter
	private int unknownFrom = ALL_CUSTOMERS;

	/** Back to "nothing known", as on first start. */
	public void reset()
	{
		requestCustomer = null;
		requestBook = null;
		lastHelped = null;
		unknownFrom = ALL_CUSTOMERS;
	}

	public boolean isKnown()
	{
		return unknownFrom == 0;
	}

	/**
	 * Customers who could have given the unknown request, excluding the last one helped (who can't
	 * give the next request). Empty when the request is known.
	 */
	public int candidates()
	{
		int c = unknownFrom;
		if (lastHelped != null && (c & ~bit(lastHelped)) != 0)
		{
			c &= ~bit(lastHelped);
		}
		return c;
	}

	/** Strips formatting tags and line breaks from widget text. */
	public static String plainText(String widgetText)
	{
		if (widgetText == null)
		{
			return "";
		}
		return widgetText.replace("<br>", " ").replaceAll("<[^>]*>", "").replaceAll("\\s+", " ").trim();
	}

	/** Classifies one customer dialogue line (plain text). */
	public static Line classify(String plain)
	{
		String t = plain.toLowerCase(java.util.Locale.ROOT);
		if (Book.findTitleIn(plain) != null)
		{
			return Line.REQUEST;
		}
		if (containsAny(t, DELIVERED_PHRASES))
		{
			return Line.DELIVERED;
		}
		if (containsAny(t, BUSY_PHRASES))
		{
			return Line.BUSY_ELSEWHERE;
		}
		if (containsAny(t, ALREADY_HELPED_PHRASES))
		{
			return Line.ALREADY_HELPED;
		}
		return Line.OTHER;
	}

	/**
	 * Updates the state from a line the customer said.
	 *
	 * @param widgetText raw dialogue widget text (tags allowed)
	 * @return what the line meant
	 */
	public Line onDialogue(Customer customer, String widgetText)
	{
		String plain = plainText(widgetText);
		Line line = classify(plain);
		switch (line)
		{
			case REQUEST:
			{
				Book book = Book.findTitleIn(plain);
				if (book.isRequestable())
				{
					requestCustomer = customer;
					requestBook = book;
					unknownFrom = 0;
				}
				break;
			}
			case DELIVERED:
				requestCustomer = null;
				requestBook = null;
				lastHelped = customer;
				unknownFrom = 0;
				break;
			case BUSY_ELSEWHERE:
				if (isKnown() && requestCustomer != null && requestCustomer != customer)
				{
					break;
				}
				// Either we didn't know, or what we thought contradicts the game: the request is someone else's.
				int from = (isKnown() ? ALL_CUSTOMERS : unknownFrom) & ~bit(customer);
				requestCustomer = null;
				requestBook = null;
				unknownFrom = from != 0 ? from : ALL_CUSTOMERS & ~bit(customer);
				break;
			case ALREADY_HELPED:
				lastHelped = customer;
				if (requestCustomer == customer)
				{
					// We thought they were waiting on a book; they aren't, so it was handed in elsewhere.
					requestCustomer = null;
					requestBook = null;
					unknownFrom = ALL_CUSTOMERS & ~bit(customer);
				}
				else if (!isKnown())
				{
					unknownFrom &= ~bit(customer);
					// Every customer ruled out: there is no request.
				}
				break;
			default:
				break;
		}
		return line;
	}

	/** Compact form for saving between sessions. */
	public String serialize()
	{
		return "v1:" + unknownFrom + ':' + idx(requestCustomer) + ':' + (requestBook == null ? -1 : requestBook.ordinal())
			+ ':' + idx(lastHelped);
	}

	/** Restores {@link #serialize()} output. Anything unreadable resets to "nothing known". */
	public void restore(String saved)
	{
		reset();
		if (saved == null || !saved.startsWith("v1:"))
		{
			return;
		}
		try
		{
			String[] p = saved.substring(3).split(":");
			int from = Integer.parseInt(p[0]);
			int c = Integer.parseInt(p[1]);
			int b = Integer.parseInt(p[2]);
			int last = Integer.parseInt(p[3]);
			if (from < 0 || from > ALL_CUSTOMERS || c < -1 || c >= Customer.COUNT || b < -1
				|| b >= Book.REQUESTABLE_COUNT || last < -1 || last >= Customer.COUNT || (c < 0) != (b < 0))
			{
				return;
			}
			unknownFrom = from;
			requestCustomer = c < 0 ? null : Customer.byIndex(c);
			requestBook = b < 0 ? null : Book.byOrdinal(b);
			lastHelped = last < 0 ? null : Customer.byIndex(last);
			if (from != 0 && requestCustomer != null)
			{
				reset();
			}
		}
		catch (RuntimeException e)
		{
			reset();
		}
	}

	private static int bit(Customer c)
	{
		return 1 << c.ordinal();
	}

	private static int idx(Customer c)
	{
		return c == null ? -1 : c.ordinal();
	}

	private static boolean containsAny(String text, String[] phrases)
	{
		for (String p : phrases)
		{
			if (text.contains(p))
			{
				return true;
			}
		}
		return false;
	}
}
