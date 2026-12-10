package com.vinnyvangogh.shoppingrun;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

/**
 * Settings for Shopping Run.
 *
 * <p>The group name and every {@code keyName} below are frozen once a version
 * is live on the Plugin Hub: renaming one silently resets that setting for
 * every user who has it. On startUp, {@link ShoppingRunPlugin} copies every key
 * from the previous {@code group-shopping} group once when this group has none,
 * and falls back to older settings while ours are unset. The lists themselves
 * live here too, per RuneScape profile ({@link ShoppingStore}), never as
 * settings shown on the panel.
 */
@ConfigGroup(ShoppingRunConfig.GROUP)
public interface ShoppingRunConfig extends Config
{
	/** Frozen. See the class javadoc. */
	String GROUP = "shoppingrun";
	String KEY_SHOP_ALERT = "shoppingShopAlert";
	String KEY_PATH_STOP = "overlayPathStop";
	String KEY_REQUEST_BANNERS = "requestBanners";
	String KEY_SIDEBAR_POSITION = "sidebarPosition";
	int DEFAULT_SIDEBAR_POSITION = 10;

	@ConfigItem(
		keyName = KEY_SHOP_ALERT,
		name = "Shop alert",
		description = "A chat line near a shop selling something a list needs, once per visit",
		position = 0
	)
	default boolean shoppingShopAlert()
	{
		return false;
	}

	@ConfigItem(
		keyName = KEY_PATH_STOP,
		name = "Path stop card",
		description = "While pathing with Path to: the stop, what to get there and for whom",
		position = 1
	)
	default boolean overlayPathStop()
	{
		return false;
	}

	@ConfigItem(
		keyName = KEY_REQUEST_BANNERS,
		name = "Request alerts",
		description = "A chat line when a party member asks for items, says they will get one, or a request is done",
		position = 2
	)
	default boolean requestBanners()
	{
		return true;
	}

	@Range(min = -99, max = 99)
	@ConfigItem(
		keyName = KEY_SIDEBAR_POSITION,
		name = "Sidebar position",
		description = "Where the Shopping Run icon sits in the sidebar. Lower numbers sit higher",
		position = 3
	)
	default int sidebarPosition()
	{
		return DEFAULT_SIDEBAR_POSITION;
	}
}
