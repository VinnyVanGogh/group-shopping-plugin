package com.vinnyvangogh.groupshopping;

import java.util.function.Supplier;

/**
 * Where this plugin keeps its lists, requests and claims between sessions: its own config group
 * ({@link GroupShoppingConfig#GROUP}), one entry per RuneScape profile, so each character has its own book. Nothing
 * here depends on any other plugin.
 *
 * <p>Writes are batched: a change only marks the book, and {@link #flush} (each game tick, on a profile switch and
 * on shutdown) writes it once. The profile a book was read from is the one it is written back to, so a switch never
 * saves one character's lists under another's.
 */
final class ShoppingStore
{
	/** The whole book, as {@link ShoppingSync#toCache} JSON. */
	static final String KEY_STATE = "state";
	/** The bank as last seen, so lists can be judged before the bank is opened again. */
	static final String KEY_BANK = "bank";
	/** Set once the one-time import of older saved lists has run for this profile. */
	static final String KEY_IMPORTED = "imported";

	/** The config calls this needs, per profile, so it runs in tests without a client. */
	interface Prefs
	{
		String get(String profile, String key);

		void set(String profile, String key, String value);
	}

	private final Prefs prefs;
	private volatile String profile;
	private volatile boolean dirty;

	ShoppingStore(Prefs prefs)
	{
		this.prefs = prefs;
	}

	/** The profile being kept, or null before one is known (logged out, nothing read yet). */
	String profile()
	{
		return profile;
	}

	/**
	 * Starts keeping {@code next}'s book and returns what it holds (null when nothing). Call {@link #flush} for the
	 * old profile first.
	 */
	String open(String next)
	{
		profile = next;
		dirty = false;
		return next == null ? null : prefs.get(next, KEY_STATE);
	}

	/** The book changed; written on the next {@link #flush}. Ignored before a profile is open. */
	void changed()
	{
		if (profile != null)
		{
			dirty = true;
		}
	}

	/** Writes the book once when it changed. True when it wrote. */
	boolean flush(Supplier<String> state)
	{
		String p = profile;
		if (p == null || !dirty)
		{
			return false;
		}
		dirty = false;
		prefs.set(p, KEY_STATE, state.get());
		return true;
	}

	/** What the bank held the last time this profile saw it ({@link ItemCounts#toJson} pairs); null when never seen. */
	String bank()
	{
		String p = profile;
		return p == null ? null : prefs.get(p, KEY_BANK);
	}

	/** Remembers the bank for this profile; null forgets it. Ignored before a profile is open. */
	void saveBank(String json)
	{
		String p = profile;
		if (p != null)
		{
			prefs.set(p, KEY_BANK, json);
		}
	}

	boolean imported()
	{
		String p = profile;
		return p != null && "true".equals(prefs.get(p, KEY_IMPORTED));
	}

	void markImported()
	{
		String p = profile;
		if (p != null)
		{
			prefs.set(p, KEY_IMPORTED, "true");
		}
	}
}
