package com.vinnyvangogh.groupshopping;

import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * GIM Utilities' Shopping settings, copied in once (docs/contracts/group-shopping-v1.md, "Config migration"). GIM's
 * stored values are only read, never changed or deleted; a value of ours already set always wins.
 */
final class ConfigMigration
{
	/** GIM Utilities' config group, read-only. */
	static final String GIM_GROUP = "gimutilities";
	/** The per-character open lists and items ({@link ShopFolds}), kept in the RuneLite profile. */
	static final String KEY_OPEN = "shoppingOpen";
	/** The account-wide keys copied, under the same names. */
	static final String[] KEYS = {GroupShoppingConfig.KEY_SHOP_ALERT, GroupShoppingConfig.KEY_PATH_STOP};

	private ConfigMigration()
	{
	}

	/**
	 * Copies each of {@code keys} from GIM's value ({@code gim}) into ours ({@code ours}/{@code set}) when ours is
	 * unset and GIM's is not. Returns how many were copied.
	 */
	static int copy(String[] keys, Function<String, String> gim, Function<String, String> ours,
		BiConsumer<String, String> set)
	{
		int n = 0;
		for (String key : keys)
		{
			if (ours.apply(key) != null)
			{
				continue;
			}
			String value = gim.apply(key);
			if (value != null)
			{
				set.accept(key, value);
				n++;
			}
		}
		return n;
	}
}
