package com.vinnyvangogh.shoppingrun;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.awt.image.BufferedImage;
import net.runelite.client.util.ImageUtil;
import org.junit.Test;

public class SidebarIconTest
{
	@Test
	public void iconResourceLoads()
	{
		BufferedImage raw = ImageUtil.loadImageResource(ShoppingRunPlugin.class, "icon.png");
		assertNotNull(raw);
		assertEquals(48, raw.getWidth());
		assertEquals(48, raw.getHeight());
	}

	@Test
	public void sidebarIconIs16x16()
	{
		BufferedImage icon = ShoppingRunPlugin.icon();
		assertNotNull(icon);
		assertEquals(16, icon.getWidth());
		assertEquals(16, icon.getHeight());
	}
}
