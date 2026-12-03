package com.vinnyvangogh.groupshopping;

import com.vinnyvangogh.testkit.ui.RuneLiteLook;
import com.vinnyvangogh.testkit.ui.SwingDriver;
import java.awt.Component;
import java.awt.Container;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.JLabel;
import net.runelite.client.ui.PluginPanel;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Board 2026-11-30: nobody scrolls right. The panel never asks for more than the sidebar, however long the names. */
public class ShoppingPanelWidthTest
{
	private static final int WIDTH = PluginPanel.PANEL_WIDTH;
	private static final String LONG_LIST = "AVeryLongListNameWithNoSpacesAtAllThatKeepsGoingAndGoingPastTheSidebarEdge";
	private static final String LONG_MEMBER = "AnExtremelyLongPartyMemberDisplayNameThatNeverEnds";

	@Before
	public void lookLikeRuneLite()
	{
		try
		{
			SwingDriver.onEdt(RuneLiteLook::install);
			SwingDriver.onEdt(() -> new JLabel("x").getPreferredSize());
			org.mockito.Mockito.mock(net.runelite.client.game.ItemManager.class);
		}
		catch (Throwable t)
		{
			Assume.assumeNoException("fonts or Mockito unavailable", t);
		}
	}

	private static ShoppingFixture longNames(boolean syncing)
	{
		return new ShoppingFixture().show(ShoppingFixture.shoppingScene(syncing, LONG_LIST, LONG_MEMBER));
	}

	@Test
	public void preferredWidthStaysWithinTheSidebarWithLongNames()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = longNames(true);
			assertTrue("folded: " + f.panel.getPreferredSize(), f.panel.getPreferredSize().width <= WIDTH);
			// the card title is HTML-wrapped (and may be cut), so find the label by part of the name
			JLabel name = f.ui.all(JLabel.class).stream()
				.filter(l -> l.getText() != null && l.getText().contains(LONG_LIST.substring(0, 20)))
				.findFirst().orElseThrow(() -> new AssertionError("no label holding the long list name"));
			f.ui.click(name);
			f.ui.layout(WIDTH);
			assertTrue("open: " + f.panel.getPreferredSize(), f.panel.getPreferredSize().width <= WIDTH);
			assertTrue(widest(f.panel) + " is wider than the sidebar", widest(f.panel) <= WIDTH);
		});
	}

	@Test
	public void noContentIsWiderThanThePanelWhenNarrowedToo()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = longNames(false);
			f.ui.layout(WIDTH);
			assertTrue(widest(f.panel) <= WIDTH);
		});
	}

	@Test
	public void aLongPathButtonWrapsInsteadOfRunningPastTheEdge()
	{
		SwingDriver.onEdt(() ->
		{
			String label = "Path to next: Betty's Magic Emporium (Port Sarim) (1 of 3 stops)";
			javax.swing.JPanel b = ShoppingTab.pathButton(label, ShopCards.CARD_TEXT, () -> { });
			assertTrue("button " + b.getPreferredSize(), b.getPreferredSize().width <= ShopCards.CARD_TEXT);
			javax.swing.JPanel shortOne = ShoppingTab.pathButton("Path to: Bob", ShopCards.CARD_TEXT, () -> { });
			assertTrue("a long label wraps onto more lines than a short one",
				b.getPreferredSize().height > shortOne.getPreferredSize().height);
			javax.swing.JPanel r = ShoppingTab.pathButton("Path to: Martin Thwait's Lost and Found", ShopCards.ROW_TEXT,
				() -> { });
			assertTrue("row button " + r.getPreferredSize(), r.getPreferredSize().width <= ShopCards.ROW_TEXT);
		});
	}

	@Test
	public void scrollsUpAndDownOnly()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = longNames(true);
			JScrollPane scroll = new SwingDriver(f.panel).all(JScrollPane.class).get(0);
			assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER, scroll.getHorizontalScrollBarPolicy());
			assertTrue(((javax.swing.Scrollable) scroll.getViewport().getView()).getScrollableTracksViewportWidth());
		});
	}

	/** The furthest right edge, in the panel's own coordinates, of any visible component laid out below it. */
	private static int widest(Container root)
	{
		return right(root, root);
	}

	private static int right(Container root, Container parent)
	{
		int max = 0;
		for (Component c : parent.getComponents())
		{
			if (!c.isVisible() || c.getWidth() == 0)
			{
				continue;
			}
			java.awt.Point at = javax.swing.SwingUtilities.convertPoint(parent, c.getLocation(), root);
			max = Math.max(max, at.x + c.getWidth());
			if (c instanceof Container)
			{
				max = Math.max(max, right(root, (Container) c));
			}
		}
		return max;
	}
}
