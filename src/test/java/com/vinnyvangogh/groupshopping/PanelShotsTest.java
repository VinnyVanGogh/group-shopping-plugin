package com.vinnyvangogh.groupshopping;

import com.vinnyvangogh.testkit.ui.RuneLiteLook;
import com.vinnyvangogh.testkit.ui.SwingDriver;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

/**
 * Board review shots of the sidebar at the default 225px width. Only runs when {@code docs/images/.shots} exists (an
 * untracked marker); its text is the file suffix, e.g. "before" writes {@code docs/images/panel-folded-before.png}.
 */
public class PanelShotsTest
{
	private static final File MARKER = new File("docs/images/.shots");
	private static final double SCALE = 2.0;

	@Before
	public void ready() throws Exception
	{
		Assume.assumeTrue("no docs/images/.shots marker", MARKER.isFile());
		try
		{
			SwingDriver.onEdt(RuneLiteLook::install);
			SwingDriver.onEdt(() -> new JLabel("x").getPreferredSize());
			org.mockito.Mockito.mock(net.runelite.client.game.ItemManager.class);
		}
		catch (Throwable t)
		{
			// A marker was asked for, so say why it cannot be done rather than skip.
			throw new AssertionError("cannot render: " + t, t);
		}
	}

	private static String suffix() throws Exception
	{
		return new String(Files.readAllBytes(MARKER.toPath()), StandardCharsets.UTF_8).trim();
	}

	/** The scene with a long change log, as the Board saw it. */
	static ShoppingTab.View busy()
	{
		ShoppingTab.View v = ShoppingFixture.shoppingScene(true);
		List<ShoppingSync.Change> history = new ArrayList<>();
		long now = System.currentTimeMillis();
		String[] who = {"Moss Kettle added list cox", "Moss Kettle asked for Shark and Lobster",
			"Ember Fox renamed a list to cox", "Moss Kettle removed the list Bank run",
			"Ember Fox added the list Ancient Magicks", "Moss Kettle closed a request", "Ember Fox shared My errands",
			"Moss Kettle added list Slayer"};
		for (int i = 0; i < who.length; i++)
		{
			history.add(new ShoppingSync.Change(now - (i + 1) * 60_000L, who[i]));
		}
		return new ShoppingTab.View(v.cards, v.presets, v.roster, history, v.loggedIn, v.syncing, v.requests, v.self,
			v.paths, v.pathing);
	}

	private static void shot(String name, BufferedImage image) throws Exception
	{
		SwingDriver.writePng(image, new File("docs/images/panel-" + name + "-" + suffix() + ".png"));
	}

	@Test
	public void folded() throws Exception
	{
		BufferedImage[] out = new BufferedImage[1];
		SwingDriver.onEdt(() -> out[0] = new ShoppingFixture().show(busy()).ui.render(ShoppingFixture.PANEL_WIDTH, 0,
			SCALE));
		shot("folded", out[0]);
	}

	@Test
	public void open() throws Exception
	{
		BufferedImage[] out = new BufferedImage[1];
		SwingDriver.onEdt(() ->
		{
			ShoppingFixture f = new ShoppingFixture().show(busy());
			f.ui.click(f.ui.label("cox"));
			f.ui.layout(ShoppingFixture.PANEL_WIDTH);
			f.ui.click(f.ui.label("requests"));
			f.ui.layout(ShoppingFixture.PANEL_WIDTH);
			out[0] = f.ui.render(ShoppingFixture.PANEL_WIDTH, 0, SCALE);
		});
		shot("open", out[0]);
	}
}
