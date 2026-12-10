package com.vinnyvangogh.shoppingrun;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * One-time config migrations (docs/contracts/shopping-run-v2.md):
 * <ul>
 * <li>Copies every key (settings and per-profile lists) from the previous {@code group-shopping} group into
 * {@code shoppingrun} once when {@code shoppingrun} has no keys yet. Old keys are never deleted; re-running is a no-op.</li>
 * <li>Copies older Shopping settings from {@code gimutilities} read-only while ours are unset.</li>
 * </ul>
 */
final class ConfigMigration
{
	/** Previous config group, read-only during one-time migration into {@link ShoppingRunConfig#GROUP}. */
	static final String OLD_GROUP = "group-shopping";
	/** Marker written in the new group once {@link #migrateGroup} copies keys, so re-runs are always no-ops. */
	static final String KEY_MIGRATED = "migrated";
	/** Older config group, read-only. */
	static final String GIM_GROUP = "gimutilities";
	/** The per-character open lists and items ({@link ShopFolds}), kept in the RuneLite profile. */
	static final String KEY_OPEN = "shoppingOpen";
	/** The account-wide keys copied from {@link #GIM_GROUP}, under the same names. */
	static final String[] KEYS = {ShoppingRunConfig.KEY_SHOP_ALERT, ShoppingRunConfig.KEY_PATH_STOP};

	/** The config operations {@link #migrateGroup} needs, so it runs in tests without a client. */
	interface Store
	{
		List<String> globalKeys(String group);

		String getGlobal(String group, String key);

		void setGlobal(String group, String key, String value);

		List<String> profiles();

		List<String> profileKeys(String group, String profile);

		String getProfile(String group, String profile, String key);

		void setProfile(String group, String profile, String key, String value);
	}

	private ConfigMigration()
	{
	}

	/**
	 * Copies every global and per-profile key from {@code fromGroup} into {@code toGroup} once, when {@code toGroup}
	 * has no user keys yet (ignoring RuneLite's untouched default {@code @ConfigItem} entries if all three are at
	 * their defaults and no profile keys exist). Never deletes keys in {@code fromGroup}. Returns how many keys were
	 * copied; a second call is always a no-op.
	 */
	static int migrateGroup(String fromGroup, String toGroup, Store store)
	{
		List<String> profiles = store.profiles();
		for (String profile : profiles)
		{
			if (!store.profileKeys(toGroup, profile).isEmpty())
			{
				return 0;
			}
		}
		List<String> existing = store.globalKeys(toGroup);
		if (!existing.isEmpty() && !onlyUntouchedDefaults(toGroup, existing, store))
		{
			return 0;
		}
		int copied = 0;
		for (String key : store.globalKeys(fromGroup))
		{
			String value = store.getGlobal(fromGroup, key);
			if (value != null)
			{
				store.setGlobal(toGroup, key, value);
				copied++;
			}
		}
		for (String profile : profiles)
		{
			for (String key : store.profileKeys(fromGroup, profile))
			{
				String value = store.getProfile(fromGroup, profile, key);
				if (value != null)
				{
					store.setProfile(toGroup, profile, key, value);
					copied++;
				}
			}
		}
		if (copied > 0)
		{
			store.setGlobal(toGroup, KEY_MIGRATED, "true");
		}
		return copied;
	}

	/**
	 * RuneLite calls {@code setDefaultConfiguration} before {@code startUp()}, writing the three {@code @ConfigItem}
	 * defaults into the new group. Treat that exact untouched triple as "no user keys yet" so first-run migration runs.
	 */
	private static boolean onlyUntouchedDefaults(String group, List<String> keys, Store store)
	{
		if (keys.size() != 3)
		{
			return false;
		}
		return "false".equals(store.getGlobal(group, ShoppingRunConfig.KEY_SHOP_ALERT))
			&& "false".equals(store.getGlobal(group, ShoppingRunConfig.KEY_PATH_STOP))
			&& "true".equals(store.getGlobal(group, ShoppingRunConfig.KEY_REQUEST_BANNERS));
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
