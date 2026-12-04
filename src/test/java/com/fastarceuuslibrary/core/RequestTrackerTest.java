package com.fastarceuuslibrary.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class RequestTrackerTest
{
	private static final int V = 1 << Customer.VILLIA.ordinal();
	private static final int G = 1 << Customer.GRACKLEBONE.ordinal();
	private static final int S = 1 << Customer.SAM.ordinal();

	private static String quoted(Book b)
	{
		return "'<col=0000ff>" + b.getTitle() + "</col>'";
	}

	@Test
	public void everyTitleIsFoundInDialogue()
	{
		for (Book b : Book.values())
		{
			String line = "Have you found my book, human?<br>" + quoted(b);
			assertEquals(b, Book.findTitleIn(RequestTracker.plainText(line)));
			assertEquals(b, Book.byName(b.getTitle()));
			assertEquals(b, Book.byName(b.getDisplayName()));
		}
	}

	@Test
	public void titleSplitAcrossLinesStillMatches()
	{
		String line = "Have you found my book, human? '<col=0000ff>Speech of King Byrne I, on the<br>occasion of his coronation.</col>'";
		assertEquals(Book.BYRNES_CORONATION_SPEECH, Book.findTitleIn(RequestTracker.plainText(line)));
	}

	@Test
	public void startsUnknown()
	{
		RequestTracker t = new RequestTracker();
		assertFalse(t.isKnown());
		assertEquals(V | G | S, t.candidates());
	}

	@Test
	public void reminderFromExistingCustomerRevealsRequest()
	{
		// The in-game case: a request from before the plugin started, revealed by talking to Gracklebone.
		RequestTracker t = new RequestTracker();
		RequestTracker.Line line = t.onDialogue(Customer.GRACKLEBONE,
			"Have you found my book, human? " + quoted(Book.BYRNES_CORONATION_SPEECH));
		assertEquals(RequestTracker.Line.REQUEST, line);
		assertTrue(t.isKnown());
		assertEquals(Customer.GRACKLEBONE, t.getRequestCustomer());
		assertEquals(Book.BYRNES_CORONATION_SPEECH, t.getRequestBook());
	}

	@Test
	public void newRequestLines()
	{
		RequestTracker t = new RequestTracker();
		t.onDialogue(Customer.VILLIA, "You are very kind. Please find: " + quoted(Book.TWILL_ACCORD));
		assertEquals(Book.TWILL_ACCORD, t.getRequestBook());
		t.onDialogue(Customer.SAM, "I think I'd like to read: " + quoted(Book.RADAS_CENSUS));
		assertEquals(Customer.SAM, t.getRequestCustomer());
		t.onDialogue(Customer.GRACKLEBONE, "I'm looking for: " + quoted(Book.SOUL_JOURNEY));
		assertEquals(Book.SOUL_JOURNEY, t.getRequestBook());
	}

	@Test
	public void busyLinesNarrowTheUnknownRequest()
	{
		RequestTracker t = new RequestTracker();
		assertEquals(RequestTracker.Line.BUSY_ELSEWHERE, t.onDialogue(Customer.VILLIA,
			"I believe you are currently assisting another customer of this Library. I shall not trouble you with my needs at this time."));
		assertFalse(t.isKnown());
		assertEquals(G | S, t.candidates());
		assertEquals(RequestTracker.Line.BUSY_ELSEWHERE, t.onDialogue(Customer.SAM,
			"I'll grab you later when you're not busy helping someone else."));
		assertEquals(G, t.candidates());
	}

	@Test
	public void gracklebonesBusyLine()
	{
		RequestTracker t = new RequestTracker();
		assertEquals(RequestTracker.Line.BUSY_ELSEWHERE,
			t.onDialogue(Customer.GRACKLEBONE, "Aren't you helping someone else at the moment? Don't let me interrupt."));
		assertEquals(V | S, t.candidates());
	}

	@Test
	public void busyLineContradictingKnownStateMakesItUnknown()
	{
		RequestTracker t = new RequestTracker();
		t.onDialogue(Customer.VILLIA, "Thank you very much. In return, please accept a token of my thanks.");
		assertTrue(t.isKnown());
		assertNull(t.getRequestBook());
		// We believed there was no request, but Sam says we're helping someone.
		t.onDialogue(Customer.SAM, "I'll grab you later when you're not busy helping someone else.");
		assertFalse(t.isKnown());
		// Villia was helped last, so it must be Gracklebone.
		assertEquals(G, t.candidates());
	}

	@Test
	public void busyLineConsistentWithKnownRequestChangesNothing()
	{
		RequestTracker t = new RequestTracker();
		t.onDialogue(Customer.SAM, "I think I'd like to read: " + quoted(Book.RADAS_CENSUS));
		t.onDialogue(Customer.VILLIA, "I believe you are currently assisting another customer of this Library.");
		assertTrue(t.isKnown());
		assertEquals(Book.RADAS_CENSUS, t.getRequestBook());
	}

	@Test
	public void deliveryClearsRequestAndRecordsCustomer()
	{
		String[] lines = {
			"Thank you very much. In return, please accept a token of my thanks.",
			"Thanks, human. You can have this other book that I don't want.",
			"Thanks, I'll get on with reading it. Meanwhile, you can have this other book of mine - I won't be wanting to read it again.",
		};
		Customer[] who = {Customer.VILLIA, Customer.GRACKLEBONE, Customer.SAM};
		for (int i = 0; i < 3; i++)
		{
			RequestTracker t = new RequestTracker();
			t.onDialogue(who[i], "I'm looking for: " + quoted(Book.HOSIDIUS_LETTER));
			assertEquals(RequestTracker.Line.DELIVERED, t.onDialogue(who[i], lines[i]));
			assertTrue(t.isKnown());
			assertNull(t.getRequestBook());
			assertEquals(who[i], t.getLastHelped());
		}
	}

	@Test
	public void alreadyHelpedRulesOutThatCustomer()
	{
		RequestTracker t = new RequestTracker();
		assertEquals(RequestTracker.Line.ALREADY_HELPED,
			t.onDialogue(Customer.SAM, "Thanks for finding the book. I'll have to think up what I need next."));
		assertEquals(Customer.SAM, t.getLastHelped());
		assertEquals(V | G, t.candidates());
		t.onDialogue(Customer.VILLIA, "Thank you for finding my book. It is most interesting.");
		t.onDialogue(Customer.GRACKLEBONE, "Thanks for finding my book. I'm learning such a lot here.");
		// Nobody is waiting on a book.
		assertTrue(t.isKnown());
		assertNull(t.getRequestBook());
	}

	@Test
	public void alreadyHelpedFromSupposedRequesterClearsStaleRequest()
	{
		RequestTracker t = new RequestTracker();
		t.onDialogue(Customer.VILLIA, "Please find: " + quoted(Book.TWILL_ACCORD));
		t.onDialogue(Customer.VILLIA, "Thank you for finding my book. It is most interesting.");
		assertFalse(t.isKnown());
		assertEquals(G | S, t.candidates());
	}

	@Test
	public void saveAndRestore()
	{
		RequestTracker t = new RequestTracker();
		t.onDialogue(Customer.SAM, "Thanks, I'll get on with reading it.");
		t.onDialogue(Customer.GRACKLEBONE, "I'm looking for: " + quoted(Book.KILLING_OF_A_KING));
		RequestTracker u = new RequestTracker();
		u.restore(t.serialize());
		assertEquals(t.serialize(), u.serialize());
		assertEquals(Customer.GRACKLEBONE, u.getRequestCustomer());
		assertEquals(Book.KILLING_OF_A_KING, u.getRequestBook());
		assertEquals(Customer.SAM, u.getLastHelped());

		for (String bad : new String[]{null, "", "garbage", "v1:9:0:0:0", "v1:0:2:-1:0", "v1:0:0:99:0", "v1:x"})
		{
			u.restore(bad);
			assertFalse(bad, u.isKnown());
			assertNull(u.getRequestBook());
		}
	}
}
