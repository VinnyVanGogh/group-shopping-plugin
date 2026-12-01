package com.vinnyvangogh.groupshopping;

import com.vinnyvangogh.testkit.ui.RuneLiteLook;
import com.vinnyvangogh.testkit.ui.SwingDriver;
import java.awt.Container;
import java.awt.Point;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * At the default 225px sidebar no button or checkbox text is cut off, no field runs past the right edge, and the
 * actions live behind one "..." button per card instead of a row of buttons (Board 2026-11-30: "Rename Close Ren...").
 */
public class ShoppingTabLayoutTest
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
			Assume.assumeNoException("fonts or Mockito unavailable", t);
		}
	}

	/** Buttons and checkboxes given less width than their text needs, and anything past the panel's right edge. */
	static List<String> clippedControls(ShoppingFixture f)
	{
		Container root = f.ui.root();
		List<String> out = new ArrayList<>();
		for (AbstractButton b : f.ui.all(AbstractButton.class))
		{
			Point at = SwingUtilities.convertPoint(b.getParent(), b.getLocation(), root);
			boolean narrow = b.getWidth() + 1 < b.getPreferredSize().width;
			boolean past = at.x + b.getWidth() > root.getWidth();
			if (narrow || past)
			{
				out.add("'" + SwingDriver.plain(b.getText()) + "' is " + b.getWidth() + " wide, wants "
					+ b.getPreferredSize().width + ", at x " + at.x);
			}
		}
		for (JTextField t : f.ui.all(JTextField.class))
		{
			Point at = SwingUtilities.convertPoint(t.getParent(), t.getLocation(), root);
			if (at.x + t.getWidth() > root.getWidth())
			{
				out.add("field '" + t.getToolTipText() + "' runs past the right edge");
			}
		}
		return out;
	}

	private static ShoppingFixture open(ShoppingTab.View view, String... headers)
	{
		ShoppingFixture f = new ShoppingFixture().show(view);
		for (String h : headers)
		{
			f.ui.click(f.ui.label(h));
			f.ui.layout(WIDTH);
		}
		return f;
	}

	@Test
	public void foldedPanelHasNoClippedControls()
	{
		SwingDriver.onEdt(() ->
		{
			assertEquals(new ArrayList<String>(), clippedControls(open(PanelShotsTest.busy())));
			assertEquals(new ArrayList<String>(), clippedControls(open(ShoppingFixture.shoppingScene(false))));
		});
	}

	@Test
	public void everythingOpenHasNoClippedControls()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = open(PanelShotsTest.busy(), "cox", "requests", ShoppingTab.RECENT_CHANGES);
			assertEquals(new ArrayList<String>(), clippedControls(f));
			f.ui.assertShows("I'll get it");
		});
	}

	@Test
	public void longMemberNamesStillFit()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingTab.View v = ShoppingFixture.shoppingScene(true);
			ShoppingTab.View longNames = new ShoppingTab.View(v.cards, v.presets,
				Arrays.asList("Twelve Chars", "Another Long1", "Short"), v.history, v.loggedIn, v.syncing,
				v.requests, v.self, v.paths, v.pathing);
			assertEquals(new ArrayList<String>(), clippedControls(open(longNames)));
		});
	}

	@Test
	public void actionsAreOneMenuButtonPerCardNotARowOfButtons()
	{
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = open(ShoppingFixture.shoppingScene(true), "cox");
			for (String old : new String[]{"Rename", "Remove", "Close", "Share"})
			{
				for (AbstractButton b : f.ui.all(AbstractButton.class))
				{
					assertTrue("a '" + old + "' button is back on the card", !old.equals(SwingDriver.plain(
						b.getText())));
				}
			}
			assertTrue(f.ui.button("...").getWidth() >= ShopCards.MENU_WIDTH - 1);
		});
	}
}
