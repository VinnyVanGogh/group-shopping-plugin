package com.vinnyvangogh.shoppingrun;

import java.awt.image.BufferedImage;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;

/**
 * Owns the sidebar button. The priority is fixed: players reorder sidebar icons by dragging them
 * in RuneLite, so there is no setting for it.
 */
final class SidebarButton
{
	static final int PRIORITY = 10;

	private final ClientToolbar toolbar;
	private final String tooltip;
	private final BufferedImage icon;
	private final PluginPanel panel;
	private NavigationButton button;

	SidebarButton(ClientToolbar toolbar, String tooltip, BufferedImage icon, PluginPanel panel)
	{
		this.toolbar = toolbar;
		this.tooltip = tooltip;
		this.icon = icon;
		this.panel = panel;
	}

	/** Adds the button once; a second call returns the existing one. */
	synchronized NavigationButton place()
	{
		if (button == null)
		{
			button = NavigationButton.builder()
				.tooltip(tooltip)
				.icon(icon)
				.priority(PRIORITY)
				.panel(panel)
				.build();
			toolbar.addNavigation(button);
		}
		return button;
	}

	synchronized NavigationButton current()
	{
		return button;
	}

	synchronized void remove()
	{
		if (button != null)
		{
			toolbar.removeNavigation(button);
			button = null;
		}
	}
}
