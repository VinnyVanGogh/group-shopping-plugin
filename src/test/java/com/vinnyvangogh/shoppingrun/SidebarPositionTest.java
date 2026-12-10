package com.vinnyvangogh.shoppingrun;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.awt.image.BufferedImage;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;
import org.junit.Test;
import org.mockito.InOrder;

public class SidebarPositionTest
{
	@Test
	public void defaultIsTen()
	{
		ShoppingRunConfig config = new ShoppingRunConfig()
		{
		};
		assertEquals(10, config.sidebarPosition());
	}

	@Test
	public void keyIsDeclaredInTheConfigGroup()
	{
		assertEquals("shoppingrun", ShoppingRunConfig.GROUP);
		assertEquals("sidebarPosition", ShoppingRunConfig.KEY_SIDEBAR_POSITION);
	}

	@Test
	public void changeReplacesButtonKeepingPanelAndIcon()
	{
		ClientToolbar toolbar = mock(ClientToolbar.class);
		PluginPanel panel = mock(PluginPanel.class);
		BufferedImage icon = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		SidebarButton sb = new SidebarButton(toolbar, "Shopping Run", icon, panel);
		assertNull(sb.current());

		NavigationButton first = sb.apply(10);
		NavigationButton second = sb.apply(-5);

		assertNotSame(first, second);
		assertEquals(10, first.getPriority());
		assertEquals(-5, second.getPriority());
		assertSame(panel, second.getPanel());
		assertSame(icon, second.getIcon());
		assertSame(second, sb.current());
		InOrder order = inOrder(toolbar);
		order.verify(toolbar).addNavigation(first);
		order.verify(toolbar).removeNavigation(first);
		order.verify(toolbar).addNavigation(second);

		sb.remove();
		assertNull(sb.current());
	}

	/** Board review #16: onConfigChanged queues apply(); shutDown's remove() can run first. */
	@Test
	public void configChangeQueuedBeforeShutdownAddsNoButton()
	{
		ClientToolbar toolbar = mock(ClientToolbar.class);
		PluginPanel panel = mock(PluginPanel.class);
		BufferedImage icon = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		SidebarButton sb = new SidebarButton(toolbar, "Shopping Run", icon, panel);
		NavigationButton first = sb.apply(10);

		// Same capture as ShoppingRunPlugin.onConfigChanged: the lambda holds sb, not the field.
		Runnable queued = () -> sb.apply(-5);
		sb.remove();
		queued.run();

		assertNull(sb.current());
		assertNull(sb.apply(3));
		verify(toolbar, times(1)).addNavigation(any(NavigationButton.class));
		verify(toolbar).addNavigation(first);
		verify(toolbar).removeNavigation(first);
		verifyNoMoreInteractions(toolbar);
	}
}
