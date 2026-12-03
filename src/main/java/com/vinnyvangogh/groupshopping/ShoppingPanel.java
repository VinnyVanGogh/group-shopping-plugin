package com.vinnyvangogh.groupshopping;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * The sidebar panel, "Shopping Run": a title, then solo and group lists and requests ({@link ShoppingTab}). The tab
 * keeps 8px of air on every side, which is what {@link ShopCards#TAB_TEXT} assumes. Swing thread only.
 *
 * <p>It never scrolls sideways (Board 2026-11-30): it is not wrapped by {@link PluginPanel}, it scrolls vertically
 * only, and its body tracks the viewport's width, so whatever is too wide for the sidebar is cut to fit instead.
 */
final class ShoppingPanel extends PluginPanel
{
	static final String TITLE = "Shopping Run";
	private static final int PAD = 8;

	private final ShoppingTab tab;
	private final JPanel body = new GroupShoppingPanel.Column();

	ShoppingPanel(ShoppingTab tab)
	{
		super(false);
		this.tab = tab;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		JLabel title = new JLabel(TITLE);
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setBorder(new EmptyBorder(PAD, PAD, 0, PAD));
		add(title, BorderLayout.NORTH);
		body.setBackground(ColorScheme.DARK_GRAY_COLOR);
		body.setBorder(new EmptyBorder(0, PAD, PAD, PAD));
		JPanel wrap = new Wrap();
		wrap.setBackground(ColorScheme.DARK_GRAY_COLOR);
		wrap.add(body, BorderLayout.NORTH);
		JScrollPane scroll = new JScrollPane(wrap, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(null);
		scroll.getVerticalScrollBar().setPreferredSize(new Dimension(PAD, 0));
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

	/**
	 * The scroll view: always exactly the viewport's width, so the widest control can never stretch the tab past the
	 * sidebar (a plain panel is as wide as its widest child, which pushed buttons off the right edge).
	 */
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
}
