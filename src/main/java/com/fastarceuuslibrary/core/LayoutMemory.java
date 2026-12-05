package com.fastarceuuslibrary.core;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Value;

/**
 * Remembers the identified layout per world between sessions, and decides whether a saved layout is
 * still likely to be current.
 * <p>
 * Books shuffle every 80-100 minutes, independently on each world. Two facts bound the risk:
 * <ul>
 * <li>If we saw the shuffle message, the next shuffle can't come for {@link #SHUFFLE_MIN_MS}, so a
 * layout found after it is certain until then.</li>
 * <li>Otherwise we only know when a search last found a book where the layout said it would be. A
 * shuffle could come at any moment after that, so the layout is only trusted for
 * {@link #UNTIMED_TRUST_MS} (still current at least ~80% of the time).</li>
 * </ul>
 * Either way the tracker double-checks on the next search and starts over if it's wrong.
 */
public final class LayoutMemory
{
	public static final long SHUFFLE_MIN_MS = 80 * 60_000L;
	public static final long SHUFFLE_MAX_MS = 100 * 60_000L;
	public static final long UNTIMED_TRUST_MS = 20 * 60_000L;
	/** Re-confirming the same layout is written to the config at most this often. */
	public static final long SAVE_INTERVAL_MS = 60_000L;
	private static final int MAX_WORLDS = 8;

	/** What we know about one world. */
	@Value
	public static class Entry
	{
		/** Layout id, or -1 if none was identified since the last shuffle we know of. */
		int layoutId;
		/** When a search last found a book consistent with the layout (epoch ms), or 0. */
		long confirmedAt;
		/** When we saw the books shift on this world (epoch ms), or 0 if not seen. */
		long shuffleSeenAt;
	}

	public enum Verdict
	{
		/** Can't have shuffled since: use it. */
		CERTAIN,
		/** Probably unchanged: use it, but treat it as unconfirmed until a search agrees. */
		LIKELY,
		/** Too old, or known to have shuffled since. */
		FORGET
	}

	private final Map<Integer, Entry> worlds = new LinkedHashMap<>();
	/** Something changed since the last {@link #save}. */
	private boolean unsaved;
	/** A change that shouldn't wait: a new layout or a shuffle. */
	private boolean urgent;
	private long savedAt;

	public static Verdict judge(Entry e, long now)
	{
		if (e == null || e.layoutId < 0 || e.confirmedAt <= 0 || now < e.confirmedAt)
		{
			return Verdict.FORGET;
		}
		boolean timed = e.shuffleSeenAt > 0 && e.confirmedAt >= e.shuffleSeenAt
			&& e.confirmedAt < e.shuffleSeenAt + SHUFFLE_MAX_MS;
		if (timed)
		{
			long since = now - e.shuffleSeenAt;
			if (since < SHUFFLE_MIN_MS)
			{
				return Verdict.CERTAIN;
			}
			if (since >= SHUFFLE_MAX_MS)
			{
				// The next shuffle is due by now, and the layout was confirmed before it.
				return Verdict.FORGET;
			}
			// 80-100 minutes after the last shuffle: it may have happened, so fall back to the untimed rule.
		}
		return now - e.confirmedAt < UNTIMED_TRUST_MS ? Verdict.LIKELY : Verdict.FORGET;
	}

	public Entry get(int world)
	{
		return worlds.get(world);
	}

	/** Records the layout for a world as confirmed at {@code now}. */
	public void confirm(int world, int layoutId, long now)
	{
		Entry old = worlds.get(world);
		long shuffle = old != null ? old.shuffleSeenAt : 0;
		urgent |= old == null || old.layoutId != layoutId;
		unsaved = true;
		put(world, new Entry(layoutId, now, shuffle));
	}

	/** Records that the books shifted on this world at {@code now}; any saved layout is void. */
	public void shuffled(int world, long now)
	{
		urgent = true;
		unsaved = true;
		put(world, new Entry(-1, 0, now));
	}

	/**
	 * Whether to write {@link #save} to the config now. A new layout or a shuffle is written straight
	 * away. Re-confirming the same layout, which happens with every book found, waits until
	 * {@link #SAVE_INTERVAL_MS} after the last write; that costs at most a minute of trust if the
	 * client closes before then.
	 */
	public boolean needsSave(long now)
	{
		return unsaved && (urgent || now - savedAt >= SAVE_INTERVAL_MS);
	}

	/** Whether anything changed since the last {@link #save}, e.g. to flush it on logout. */
	public boolean hasUnsaved()
	{
		return unsaved;
	}

	/** Marks everything as written at {@code now} and returns the text to write. */
	public String save(long now)
	{
		unsaved = false;
		urgent = false;
		savedAt = now;
		return serialize();
	}

	private void put(int world, Entry e)
	{
		worlds.remove(world);
		worlds.put(world, e);
		while (worlds.size() > MAX_WORLDS)
		{
			worlds.remove(worlds.keySet().iterator().next());
		}
	}

	/** Compact form for the config: {@code world:layout:confirmed:shuffle;...}, oldest first. */
	public String serialize()
	{
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<Integer, Entry> w : worlds.entrySet())
		{
			if (sb.length() > 0)
			{
				sb.append(';');
			}
			Entry e = w.getValue();
			sb.append(w.getKey()).append(':').append(e.layoutId).append(':').append(e.confirmedAt).append(':').append(e.shuffleSeenAt);
		}
		return sb.toString();
	}

	/** Replaces the contents with {@link #serialize()} output; unreadable entries are skipped. */
	public void restore(String saved)
	{
		worlds.clear();
		unsaved = false;
		urgent = false;
		savedAt = 0;
		if (saved == null || saved.isEmpty())
		{
			return;
		}
		for (String part : saved.split(";"))
		{
			String[] f = part.split(":");
			if (f.length != 4)
			{
				continue;
			}
			try
			{
				int world = Integer.parseInt(f[0]);
				int id = Integer.parseInt(f[1]);
				long confirmed = Long.parseLong(f[2]);
				long shuffle = Long.parseLong(f[3]);
				if (id >= -1 && id < LibraryData.LAYOUT_COUNT && confirmed >= 0 && shuffle >= 0)
				{
					put(world, new Entry(id, confirmed, shuffle));
				}
			}
			catch (NumberFormatException ignored)
			{
				// A malformed entry is dropped; the layout is found again by searching.
			}
		}
	}
}
