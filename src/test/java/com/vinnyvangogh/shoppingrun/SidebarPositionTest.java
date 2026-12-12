package com.vinnyvangogh.shoppingrun;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;
import org.junit.Test;

/** The Sidebar position setting is gone: RuneLite's drag order replaces it. */
public class SidebarPositionTest
{
	@Test
	public void configHasNoSidebarPositionItem()
	{
		for (Method m : ShoppingRunConfig.class.getDeclaredMethods())
		{
			ConfigItem item = m.getAnnotation(ConfigItem.class);
			if (item != null)
			{
				assertFalse("sidebarPosition".equals(item.keyName()));
			}
			assertFalse("sidebarPosition".equals(m.getName()));
		}
	}

	@Test
	public void priorityIsFixedAtTen()
	{
		assertEquals(10, SidebarButton.PRIORITY);
		ClientToolbar toolbar = mock(ClientToolbar.class);
		PluginPanel panel = mock(PluginPanel.class);
		BufferedImage icon = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		SidebarButton sb = new SidebarButton(toolbar, "Shopping Run", icon, panel);
		assertNull(sb.current());

		NavigationButton b = sb.place();

		assertEquals(10, b.getPriority());
		assertSame(panel, b.getPanel());
		assertSame(icon, b.getIcon());
		assertSame(b, sb.place());
		assertSame(b, sb.current());
		verify(toolbar, times(1)).addNavigation(b);
		verifyNoMoreInteractions(toolbar);

		sb.remove();
		assertNull(sb.current());
		verify(toolbar).removeNavigation(b);
	}

	/** A stale shoppingrun.sidebarPosition value, or a change event for it, must not touch the nav. */
	@Test
	public void oldSidebarPositionValueDoesNotMoveOrBreakTheButton()
	{
		ClientToolbar toolbar = mock(ClientToolbar.class);
		PluginPanel panel = mock(PluginPanel.class);
		BufferedImage icon = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		SidebarButton sb = new SidebarButton(toolbar, "Shopping Run", icon, panel);
		NavigationButton b = sb.place();

		ConfigChanged stale = new ConfigChanged();
		stale.setGroup("shoppingrun");
		stale.setKey("sidebarPosition");
		stale.setNewValue("-5");

		// The plugin has no ConfigChanged handler for it; nothing rebuilds the button.
		for (Method m : ShoppingRunPlugin.class.getDeclaredMethods())
		{
			assertFalse(m.getName(), m.getParameterCount() == 1 && m.getParameterTypes()[0] == ConfigChanged.class);
		}
		assertNotNull(stale.getKey());
		assertSame(b, sb.current());
		assertEquals(10, b.getPriority());
		verify(toolbar, times(1)).addNavigation(any(NavigationButton.class));
		verify(toolbar, times(0)).removeNavigation(any(NavigationButton.class));
	}
}
