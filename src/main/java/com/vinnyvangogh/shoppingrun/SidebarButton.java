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
	/** Set by remove(); a late apply() queued before shutDown must not re-add a nav icon. */
	private boolean closed;

	SidebarButton(ClientToolbar toolbar, String tooltip, BufferedImage icon, PluginPanel panel)
	{
		this.toolbar = toolbar;
		this.tooltip = tooltip;
		this.icon = icon;
		this.panel = panel;
	}

	/**
	 * Removes the current button, if any, and adds a rebuilt one at this priority.
	 * Returns null and does nothing once remove() has run.
	 */
	synchronized NavigationButton apply(int priority)
	{
		if (closed)
		{
			return null;
		}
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

	/** Removes the button for good: later apply() calls are no-ops. */
	synchronized void remove()
	{
		closed = true;
		if (button != null)
		{
			toolbar.removeNavigation(button);
			button = null;
		}
	}
}
