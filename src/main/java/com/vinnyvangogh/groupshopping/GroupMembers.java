package com.vinnyvangogh.groupshopping;

import java.util.Locale;

/** Name handling shared with the group's roster: Jagex names compare case-insensitively. */
final class GroupMembers
{
	private GroupMembers()
	{
	}

	/** A space may arrive as a no-break space, '_' or '-'. */
	static String key(String name)
	{
		return clean(name).replace('_', ' ').replace('-', ' ').toLowerCase(Locale.ROOT);
	}

	/** A name as the game spells it, without chat icon tags. */
	static String display(String name)
	{
		return clean(name);
	}

	private static String clean(String name)
	{
		if (name == null)
		{
			return "";
		}
		return name.replaceAll("<[^>]*>", "").replace(' ', ' ').trim();
	}
}
