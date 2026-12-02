package com.vinnyvangogh.groupshopping;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/**
 * The sidebar panel: solo and group lists and requests ({@link ShoppingTab}). Swing thread only.
 *
 * <p>It never scrolls sideways (Board 2026-11-30): it is not wrapped by {@link PluginPanel}, it scrolls vertically
 * only, and its body tracks the viewport's width, so whatever is too wide for the sidebar is cut to fit instead.
 */
final class ShoppingPanel extends PluginPanel
{
	private final ShoppingTab tab;
	private final Body body = new Body();

	ShoppingPanel(ShoppingTab tab)
	{
		super(false);
		this.tab = tab;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
		body.setBackground(ColorScheme.DARK_GRAY_COLOR);
		JPanel wrap = new Wrap();
		wrap.setBackground(ColorScheme.DARK_GRAY_COLOR);
		wrap.add(body, BorderLayout.NORTH);
		JScrollPane scroll = new JScrollPane(wrap, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(null);
		add(scroll, BorderLayout.CENTER);
	}

	/** Never asks the sidebar for more than its width, whatever is inside. */
	@Override
	public Dimension getPreferredSize()
	{
		Dimension d = super.getPreferredSize();
		return new Dimension(Math.min(d.width, PANEL_WIDTH), d.height);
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

	/** The scroll pane's view: as wide as the viewport, as tall as it needs. */
	private static final class Wrap extends JPanel implements Scrollable
	{
		Wrap()
		{
			super(new BorderLayout());
		}

		@Override
		public Dimension getPreferredSize()
		{
			Dimension d = super.getPreferredSize();
			return new Dimension(Math.min(d.width, PANEL_WIDTH), d.height);
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction)
		{
			return Math.max(16, visible.height - 16);
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}

	/** The column of cards; capped at the sidebar width so a wide child cannot widen the panel. */
	private static final class Body extends JPanel
	{
		@Override
		public Dimension getPreferredSize()
		{
			Dimension d = super.getPreferredSize();
			return new Dimension(Math.min(d.width, PANEL_WIDTH), d.height);
		}
	}
}
