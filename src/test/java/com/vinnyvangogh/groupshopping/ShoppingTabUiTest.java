package com.vinnyvangogh.groupshopping;

import com.vinnyvangogh.testkit.ui.RuneLiteLook;
import com.vinnyvangogh.testkit.ui.SwingDriver;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.event.MouseListener;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The Shopping panel, from {@link ShoppingFixture#shoppingScene}: lists start folded with a preview, opening one is
 * saved for the character, rows are one compact line with details behind a click, and no text runs past the panel.
 * Headless. Ported from GIM Utilities' ShoppingTabUiTest; hosts that cannot load fonts or inline mocks skip it.
 */
public class ShoppingTabUiTest
{
	private static final int WIDTH = ShoppingFixture.PANEL_WIDTH;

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
			// Sandboxed hosts without fonts or the inline mock maker skip these instead of failing.
			Assume.assumeNoException("fonts or Mockito unavailable", t);
		}
	}

	private static ShoppingFixture shopping(ShoppingTab.View view, String saved)
	{
		ShoppingFixture f = new ShoppingFixture();
		f.actions.openLists = saved;
		return f.show(view);
	}

	private static void click(ShoppingFixture f, Component c)
	{
		f.ui.click(c);
		f.ui.layout(WIDTH);
	}

	/** The nearest component from {@code c} up that a click reaches: the one with a mouse listener. */
	private static Component clickTarget(Component c)
	{
		for (Component p = c; p != null; p = p.getParent())
		{
			for (MouseListener l : p.getMouseListeners())
			{
				if (!(l instanceof javax.swing.ToolTipManager))
				{
					return p;
				}
			}
		}
		throw new AssertionError("nothing clickable around " + c);
	}

	@Test
	public void listsAndRequestsStartFoldedWithAPreview()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(ShoppingFixture.shoppingScene(), null);
			f.ui.assertShows("cox");
			f.ui.assertShows("Ancient Magicks");
			f.ui.assertShows("1 of 5 done");
			f.ui.assertShows("+1 more");
			f.ui.assertHides("Need 2 more");
			f.ui.assertHides("For " + ShoppingFixture.SELF);
			f.ui.assertHides("Asked by");
			assertEquals(new ArrayList<String>(), clipped(f));
		});
	}

	@Test
	public void openingAListShowsStillNeededFirstAndIsRememberedForTheCharacter()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingTab.View scene = ShoppingFixture.shoppingScene();
			ShoppingFixture f = shopping(scene, null);
			click(f, f.ui.label("cox"));
			f.ui.assertShows("Dragon warhammer 0 / 2");
			f.ui.assertShows("Need 2 more");
			f.ui.assertShows("Shark 12 / 40");
			f.ui.assertShows("Need 28 more");
			f.ui.assertShows("1 done");
			f.ui.assertHides("Coal 10 / 10");
			assertNotNull(f.actions.openLists);
			assertTrue(f.actions.openLists, f.actions.openLists.startsWith("l:"));

			ShoppingFixture again = shopping(scene, f.actions.openLists);
			again.ui.assertShows("Need 2 more");
			again.ui.assertHides("Asked by");
		});
	}

	@Test
	public void theDoneSectionAndAnItemsDetailsOpenOnClick()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(ShoppingFixture.shoppingScene(), null);
			click(f, f.ui.label("cox"));
			click(f, f.ui.label("1 done"));
			f.ui.assertShows("Coal 10 / 10");
			f.ui.assertHides("Lizardman shaman");
			click(f, clickTarget(f.ui.label("Dragon warhammer 0 / 2")));
			f.ui.assertShows("Get: Drop: Lizardman shaman (1/3,000)");
			f.ui.assertHides("Held by " + ShoppingFixture.SELF + " 12");
			click(f, clickTarget(f.ui.label("Shark 12 / 40")));
			f.ui.assertShows("Held by " + ShoppingFixture.SELF + " 12");
			assertEquals(new ArrayList<String>(), clipped(f));
		});
	}

	@Test
	public void everythingOpenStillFitsThePanel()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(ShoppingFixture.shoppingScene(), null);
			click(f, f.ui.label("cox"));
			click(f, f.ui.label("Ancient Magicks"));
			click(f, clickTarget(f.ui.label("Dragon warhammer 0 / 2")));
			assertEquals(new ArrayList<String>(), clipped(f));
		});
	}

	@Test
	public void outOfAPartyEverythingStillWorksAndSaysSo()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(ShoppingFixture.shoppingScene(false), null);
			f.ui.layout(WIDTH);
			f.ui.assertShows("Not in a RuneLite party");
			f.ui.assertShows("cox");
			f.ui.assertShows("My errands");
			f.ui.assertHides("GIM");
		});
	}

	@Test
	public void aSoloListSaysSoAndCanBeShared()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(ShoppingFixture.shoppingScene(false), null);
			f.ui.layout(WIDTH);
			click(f, f.ui.label("My errands"));
			f.ui.assertShows("Just you, not shared");
			f.ui.assertShows(ShoppingTab.MY_LISTS);
			JPopupMenu menu = (JPopupMenu) f.ui.button("...").getClientProperty("menu");
			assertNotNull(menu);
			boolean found = false;
			for (java.awt.Component c : menu.getComponents())
			{
				found |= c instanceof JMenuItem && ShoppingTab.SHARE.equals(((JMenuItem) c).getText());
			}
			assertTrue("the list's menu offers " + ShoppingTab.SHARE, found);
		});
	}

	@Test
	public void changesAreFoldedToAHeaderThenFiveThenShowMore()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(PanelShotsTest.busy(), null);
			f.ui.assertShows(ShoppingTab.RECENT_CHANGES + " (8)");
			f.ui.assertHides("Moss Kettle added list cox");
			click(f, f.ui.label(ShoppingTab.RECENT_CHANGES));
			f.ui.assertShows("Moss Kettle added list cox");
			f.ui.assertShows("Ember Fox added the list Ancient Magicks");
			f.ui.assertHides("Moss Kettle closed a request");
			f.ui.assertShows("Show more (3)");
			click(f, f.ui.label("Show more"));
			f.ui.assertShows("Moss Kettle added list Slayer");
			assertEquals(new ArrayList<String>(), clipped(f));
		});
	}

	@Test
	public void theSectionsAreNamedAndTheFormIsLabelled()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = shopping(ShoppingFixture.shoppingScene(), null);
			f.ui.assertShows("Requests");
			f.ui.assertShows(ShoppingTab.PARTY_LISTS);
			f.ui.assertShows("New list");
			f.ui.assertShows("List name");
			f.ui.assertShows("Who is it for?");
			assertNotNull(f.ui.field("Search tradeable items"));
			assertNotNull(f.ui.field("e.g. Slayer prep"));
			f.ui.assertHides("Item (tradeable items)");
		});
	}

	/** Labels whose text is cut: given less width than they ask for, or running past the panel's right edge. */
	static List<String> clipped(ShoppingFixture f)
	{
		Container root = f.ui.root();
		List<String> out = new ArrayList<>();
		for (JLabel l : f.ui.all(JLabel.class))
		{
			if (l.getText() == null || l.getText().isEmpty())
			{
				continue;
			}
			Point at = SwingUtilities.convertPoint(l.getParent(), l.getLocation(), root);
			boolean narrow = l.getWidth() + 1 < l.getPreferredSize().width;
			boolean past = at.x + l.getWidth() > root.getWidth();
			if (narrow || past)
			{
				out.add(SwingDriver.plain(l.getText()) + " (" + l.getWidth() + " of " + l.getPreferredSize().width
					+ " at x " + at.x + ")");
			}
		}
		return out;
	}
}
