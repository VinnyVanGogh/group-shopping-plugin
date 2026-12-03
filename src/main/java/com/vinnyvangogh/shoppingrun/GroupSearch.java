package com.vinnyvangogh.groupshopping;

import java.util.Map;

/** Where items can be found across the group. */
final class GroupSearch
{
	private GroupSearch()
	{
	}

	/** One place items can be: a member's bank, inventory or equipment, or group storage. */
	static final class Source
	{
		final String member;
		final String where;
		final Map<Integer, Integer> items;
		/** When the source was last seen, or -1 for "live". */
		final long seenAt;

		Source(String member, String where, Map<Integer, Integer> items, long seenAt)
		{
			this.member = member;
			this.where = where;
			this.items = items;
			this.seenAt = seenAt;
		}
	}
}
