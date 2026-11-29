package com.vinnyvangogh.groupshopping;

import net.runelite.client.util.QuantityFormatter;

/** How an item quantity or a gp value reads: the game's own stack text, or every digit. */
enum Amounts
{
	/** The game's stack text: "13.2K", "450K", "10M". */
	GAME,
	/** Every digit, comma grouped: "450,001". */
	EXACT,
	/** The game's text, then every digit when the short form dropped any: "450K (450,001)". */
	BOTH;

	private static final long SHORTENED_FROM = 10_000;

	String of(long amount)
	{
		switch (this)
		{
			case EXACT:
				return QuantityFormatter.formatNumber(amount);
			case BOTH:
				String game = QuantityFormatter.quantityToStackSize(amount);
				return Math.abs(amount) < SHORTENED_FROM ? game
					: game + " (" + QuantityFormatter.formatNumber(amount) + ")";
			default:
				return QuantityFormatter.quantityToStackSize(amount);
		}
	}
}
