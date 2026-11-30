package com.vinnyvangogh.groupshopping;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One request event a member shares with the group: a request made, an item claimed, a request done.
 * Immutable; build with {@link #of}.
 */
final class GroupEvent
{
	enum Type
	{
		REQUEST
	}

	static final int MAX_TEXT = 64;
	static final int MAX_DETAIL = 200;

	final Type type;
	final long at;
	final String member;
	final String text;
	final String detail;
	final long number;
	final Map<Integer, Integer> items;
	/** The request's id; empty when not known. */
	final String id;

	private GroupEvent(Builder b)
	{
		this.id = b.id == null ? "" : b.id;
		this.type = b.type;
		this.at = b.at;
		this.member = b.member == null ? "" : b.member;
		this.text = clip(b.text, MAX_TEXT);
		this.detail = clip(b.detail, MAX_DETAIL);
		this.number = b.number;
		this.items = Collections.unmodifiableMap(new LinkedHashMap<>(b.items));
	}

	private static String clip(String s, int max)
	{
		if (s == null)
		{
			return "";
		}
		return s.length() <= max ? s : s.substring(0, max);
	}

	static Builder of(Type type, long at, String member)
	{
		return new Builder(type, at, member);
	}

	boolean isValid()
	{
		return type != null && at > 0 && !member.isEmpty();
	}

	static final class Builder
	{
		private final Type type;
		private final long at;
		private final String member;
		private String text = "";
		private String detail = "";
		private long number;
		private Map<Integer, Integer> items = Collections.emptyMap();
		private String id = "";

		private Builder(Type type, long at, String member)
		{
			this.type = type;
			this.at = at;
			this.member = member;
		}

		Builder text(String v)
		{
			this.text = v;
			return this;
		}

		Builder detail(String v)
		{
			this.detail = v;
			return this;
		}

		Builder number(long v)
		{
			this.number = v;
			return this;
		}

		Builder id(String v)
		{
			this.id = v;
			return this;
		}

		Builder items(Map<Integer, Integer> v)
		{
			this.items = v == null ? Collections.emptyMap() : v;
			return this;
		}

		GroupEvent build()
		{
			return new GroupEvent(this);
		}
	}
}
