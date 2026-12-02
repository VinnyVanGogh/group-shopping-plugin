package com.vinnyvangogh.groupshopping;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/** Swing pieces the Shopping tab is built from: headings, wrapped text, a left-aligned column and a fold arrow. */
final class GroupShoppingPanel
{
	private GroupShoppingPanel()
	{
	}

	static JLabel heading(String text)
	{
		JLabel label = Ui.label(text, FontManager.getRunescapeBoldFont(), ColorScheme.BRAND_ORANGE);
		label.setBorder(new EmptyBorder(6, 0, 2, 0));
		return label;
	}

	/**
	 * A section header: its title in bold orange with an optional count on the right, and a rule under it, so
	 * Requests, My lists and New list read as separate blocks. {@code count} below zero draws none.
	 */
	static JPanel section(String title, int count)
	{
		JPanel bar = new JPanel(new java.awt.BorderLayout(4, 0));
		bar.setOpaque(false);
		bar.setBorder(BorderFactory.createCompoundBorder(new EmptyBorder(10, 0, 4, 0),
			BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.MEDIUM_GRAY_COLOR)));
		JLabel name = Ui.label(title, FontManager.getRunescapeBoldFont(), ColorScheme.BRAND_ORANGE);
		name.setBorder(new EmptyBorder(0, 0, 3, 0));
		bar.add(name, java.awt.BorderLayout.CENTER);
		if (count >= 0)
		{
			JLabel n = Ui.label(String.valueOf(count), FontManager.getRunescapeFont(), ShopCards.MUTED);
			n.setBorder(new EmptyBorder(0, 0, 3, 0));
			bar.add(n, java.awt.BorderLayout.EAST);
		}
		return bar;
	}

	static JLabel text(String text, Color color)
	{
		// The html wrapper makes long lines wrap at the panel width. Text from
		// peers is escaped first: a display name or item name is data, not markup.
		JLabel label = Ui.label(html(text), FontManager.getRunescapeFont(), color);
		label.setBorder(new EmptyBorder(1, 0, 1, 0));
		return label;
	}

	/** {@link #text}'s label text: escaped, wrapping at the panel width. */
	static String html(String text)
	{
		return "<html><body style='width:175px'>" + escape(text) + "</body></html>";
	}

	static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/**
	 * A vertical BoxLayout panel that left-aligns everything added to it. BoxLayout lines children up on their
	 * alignmentX; JLabel defaults to left and JPanel to centre, so a mix started labels at the middle.
	 */
	static final class Column extends JPanel
	{
		Column()
		{
			setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		}

		/** Never wider than the tab: a combo box, text field or checkbox with long text is cut, not stretched. */
		@Override
		public Dimension getPreferredSize()
		{
			Dimension d = super.getPreferredSize();
			return new Dimension(Math.min(d.width, ShopCards.TAB_TEXT), d.height);
		}

		@Override
		protected void addImpl(Component comp, Object constraints, int index)
		{
			if (comp instanceof JComponent)
			{
				((JComponent) comp).setAlignmentX(Component.LEFT_ALIGNMENT);
			}
			super.addImpl(comp, constraints, index);
		}
	}

	/** The collapse arrow on a card: pointing down when open, right when folded. */
	static final class Arrow implements Icon
	{
		private static final int SIZE = 8;
		final boolean open;

		Arrow(boolean open)
		{
			this.open = open;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(c.getForeground());
			int[] xs = open ? new int[]{x, x + SIZE, x + SIZE / 2} : new int[]{x + 1, x + SIZE - 1, x + 1};
			int[] ys = open ? new int[]{y + 2, y + 2, y + SIZE - 1} : new int[]{y, y + SIZE / 2, y + SIZE};
			g2.fillPolygon(xs, ys, 3);
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}
}
