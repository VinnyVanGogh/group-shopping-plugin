package com.vinnyvangogh.groupshopping;

import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Group Shopping.
 *
 * <p>The shape to keep: state is rebuilt once per game tick and published as
 * an immutable snapshot. Anything that renders reads the latest snapshot and
 * computes nothing itself, because rendering runs every frame and the game
 * state it describes only changes on a tick.
 */
@Slf4j
@PluginDescriptor(
	name = "Group Shopping",
	// The Plugin Hub name. getPluginDirectory() (the Filepath API, required for
	// new Hub plugins) is .runelite/plugin-data/group-shopping. Frozen like the
	// config group: changing it orphans every user's files.
	internalName = "group-shopping",
	description = "Shared shopping lists and Path to stops for your group",
	tags = {"shopping", "group", "ironman", "gim"}
)
public class GroupShoppingPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private GroupShoppingConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private GroupShoppingOverlay overlay;

	// .runelite/plugin-data/group-shopping through the Filepath API. Disk IO off the client thread.
	private final GroupShoppingFiles files = new GroupShoppingFiles(this::getPluginDirectory);

	@Provides
	GroupShoppingConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GroupShoppingConfig.class);
	}

	@Override
	protected void startUp()
	{
		// Everything registered here must be unregistered in shutDown().
		overlayManager.add(overlay);

	}

	@Override
	protected void shutDown()
	{
		// Mirror of startUp(), in reverse. Never block here: no
		// awaitTermination, no joins, no sleeps.
		overlayManager.remove(overlay);

	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		// Rebuild the snapshot here. Cheap work only: this runs 100 times a
		// minute. Scanning the whole scene belongs in a spawn/despawn
		// listener that maintains its own collection, not here.
	}

}
