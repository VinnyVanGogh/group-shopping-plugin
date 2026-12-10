package com.vinnyvangogh.shoppingrun;

import java.awt.image.BufferedImage;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;

/** Owns the sidebar button so its priority can change while the panel and icon stay the same. */
final class SidebarButton
{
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

	/** Removes the current button, if any, and adds a rebuilt one at this priority. */
	synchronized NavigationButton apply(int priority)
	{
		if (button != null)
		{
			toolbar.removeNavigation(button);
		}
		button = NavigationButton.builder()
			.tooltip(tooltip)
			.icon(icon)
			.priority(priority)
			.panel(panel)
			.build();
		toolbar.addNavigation(button);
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
