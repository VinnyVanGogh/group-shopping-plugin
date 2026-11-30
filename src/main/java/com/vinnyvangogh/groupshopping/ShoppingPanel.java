package com.vinnyvangogh.groupshopping;

import java.awt.BorderLayout;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/** The sidebar panel: solo and group lists and requests ({@link ShoppingTab}). Swing thread only. */
final class ShoppingPanel extends PluginPanel
{
	private final ShoppingTab tab;
	private final JPanel body = new JPanel();

	ShoppingPanel(ShoppingTab tab)
	{
		super(false);
		this.tab = tab;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
		body.setBackground(ColorScheme.DARK_GRAY_COLOR);
		JPanel wrap = new JPanel(new BorderLayout());
		wrap.setBackground(ColorScheme.DARK_GRAY_COLOR);
		wrap.add(body, BorderLayout.NORTH);
		add(new javax.swing.JScrollPane(wrap), BorderLayout.CENTER);
	}

	/** Redraws only when what is shown changed. */
	void render(ShoppingTab.View view)
	{
		if (!tab.changed(view))
		{
			return;
		}
		body.removeAll();
		tab.draw(body, view);
		body.revalidate();
		body.repaint();
	}
}
