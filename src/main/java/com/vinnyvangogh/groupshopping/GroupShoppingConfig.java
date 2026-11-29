package com.vinnyvangogh.groupshopping;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

/**
 * Settings for Group Shopping.
 *
 * <p>The group name and every {@code keyName} below are frozen once a version
 * is live on the Plugin Hub: renaming one silently resets that setting for
 * every user who has it. Choose them as if they were permanent, because they
 * are.
 */
@ConfigGroup(GroupShoppingConfig.GROUP)
public interface GroupShoppingConfig extends Config
{
	/** Frozen. See the class javadoc. */
	String GROUP = "group-shopping";

	@ConfigSection(
		name = "Display",
		description = "What is shown and where",
		position = 0
	)
	String displaySection = "display";

	@ConfigItem(
		keyName = "enabled",
		name = "Enabled",
		description = "Turns the readout on and off without disabling the plugin",
		section = displaySection,
		position = 0
	)
	default boolean enabled()
	{
		return true;
	}

	@ConfigItem(
		keyName = "overlayPathStop",
		name = "Path stop overlay",
		description = "Shows the next shopping stop on the Path to overlay",
		section = displaySection,
		position = 1
	)
	default boolean overlayPathStop()
	{
		return true;
	}
}
