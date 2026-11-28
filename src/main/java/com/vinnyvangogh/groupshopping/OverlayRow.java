package com.vinnyvangogh.groupshopping;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.List;

/**
 * One line of an overlay, as a description rather than as drawing code.
 *
 * <p>Several overlays each drawing their own rectangles drift apart within a
 * week: a different row height here, a different gap there, and the same
 * layout rule implemented five times with four of them subtly wrong. So an
 * overlay says what its rows <em>are</em>, and this decides what that looks
 * like.
 *
 * <p>Add a row kind by adding a factory and a private subclass. Resist adding
 * drawing code to the overlays themselves — the moment two of them draw the
 * same thing differently, this class has stopped earning its keep.
 */
abstract class OverlayRow
{
	/** How tall this row will be once drawn into the given width. */
	abstract int height(Graphics2D g, int width);

	/** Draws the row with its top-left at (x, y). */
	abstract void draw(Graphics2D g, int x, int y, int width);

	/**
	 * The narrowest this row can be drawn without losing meaning. The panel
	 * takes the widest of these, so a row that genuinely needs room gets it.
	 */
	int minimumWidth(Graphics2D g)
	{
		return 0;
	}

	// ------------------------------------------------------------------
	// Factories. These are the whole vocabulary an overlay writes in.
	// ------------------------------------------------------------------

	/** Blank space, for separating groups. */
	static OverlayRow spacer(int pixels)
	{
		return new Spacer(pixels);
	}

	/** An accent sub-heading with a rule under it. */
	static OverlayRow header(String text)
	{
		return new Header(text);
	}

	/** The one thing the overlay is really saying, drawn large. */
	static OverlayRow hero(String text, Color color)
	{
		return new Hero(text, color);
	}

	/** A left label and a right value on one line. */
	static OverlayRow line(String left, String right, Color leftColor, Color rightColor)
	{
		return new Line(left, right, leftColor, rightColor);
	}

	/** A wrapped sentence, for states that need explaining rather than counting. */
	static OverlayRow note(String text, Color color)
	{
		return new Note(text, color);
	}

	/** A labelled progress bar with a caption on the right of its label. */
	static OverlayRow bar(String label, String caption, double fraction, Color color)
	{
		return new Bar(label, caption, fraction, color);
	}

	// ------------------------------------------------------------------

	private static final class Spacer extends OverlayRow
	{
		private final int pixels;

		private Spacer(int pixels)
		{
			this.pixels = pixels;
		}

		@Override
		int height(Graphics2D g, int width)
		{
			return pixels;
		}

		@Override
		void draw(Graphics2D g, int x, int y, int width)
		{
		}
	}

	private static final class Header extends OverlayRow
	{
		private final String text;

		private Header(String text)
		{
			this.text = text;
		}

		@Override
		int height(Graphics2D g, int width)
		{
			g.setFont(OverlayTheme.boldFont());
			return g.getFontMetrics().getHeight() + 6;
		}

		@Override
		void draw(Graphics2D g, int x, int y, int width)
		{
			OverlayTheme.title(g, x, y, width, text);
		}

		@Override
		int minimumWidth(Graphics2D g)
		{
			g.setFont(OverlayTheme.boldFont());
			return g.getFontMetrics().stringWidth(text);
		}
	}

	private static final class Hero extends OverlayRow
	{
		private final String text;
		private final Color color;

		private Hero(String text, Color color)
		{
			this.text = text;
			this.color = color;
		}

		@Override
		int height(Graphics2D g, int width)
		{
			g.setFont(OverlayTheme.boldFont());
			return g.getFontMetrics().getHeight();
		}

		@Override
		void draw(Graphics2D g, int x, int y, int width)
		{
			g.setFont(OverlayTheme.boldFont());
			final FontMetrics metrics = g.getFontMetrics();
			OverlayTheme.shadowed(g, text, x, y + metrics.getAscent(), color);
		}

		@Override
		int minimumWidth(Graphics2D g)
		{
			g.setFont(OverlayTheme.boldFont());
			return g.getFontMetrics().stringWidth(text);
		}
	}

	private static final class Line extends OverlayRow
	{
		private final String left;
		private final String right;
		private final Color leftColor;
		private final Color rightColor;

		private Line(String left, String right, Color leftColor, Color rightColor)
		{
			this.left = left;
			this.right = right;
			this.leftColor = leftColor;
			this.rightColor = rightColor;
		}

		@Override
		int height(Graphics2D g, int width)
		{
			g.setFont(OverlayTheme.font());
			return g.getFontMetrics().getHeight();
		}

		@Override
		void draw(Graphics2D g, int x, int y, int width)
		{
			g.setFont(OverlayTheme.font());
			OverlayTheme.keyValue(g, x, y, width, left, leftColor, right, rightColor);
		}

		@Override
		int minimumWidth(Graphics2D g)
		{
			g.setFont(OverlayTheme.font());
			final FontMetrics metrics = g.getFontMetrics();
			// Enough for a few characters of the label plus the whole value:
			// a truncated label still reads, a truncated number lies.
			final int rightWidth = right == null ? 0 : metrics.stringWidth(right);
			return Math.min(metrics.stringWidth(left), 60) + rightWidth + 6;
		}
	}

	private static final class Note extends OverlayRow
	{
		private final String text;
		private final Color color;

		private Note(String text, Color color)
		{
			this.text = text;
			this.color = color;
		}

		@Override
		int height(Graphics2D g, int width)
		{
			g.setFont(OverlayTheme.font());
			final FontMetrics metrics = g.getFontMetrics();
			return Math.max(1, OverlayTheme.wrap(metrics, text, width).size()) * metrics.getHeight();
		}

		@Override
		void draw(Graphics2D g, int x, int y, int width)
		{
			g.setFont(OverlayTheme.font());
			final FontMetrics metrics = g.getFontMetrics();
			int baseline = y + metrics.getAscent();
			for (String line : OverlayTheme.wrap(metrics, text, width))
			{
				OverlayTheme.shadowed(g, line, x, baseline, color);
				baseline += metrics.getHeight();
			}
		}
	}

	private static final class Bar extends OverlayRow
	{
		private static final int BAR_HEIGHT = 9;

		private final String label;
		private final String caption;
		private final double fraction;
		private final Color color;

		private Bar(String label, String caption, double fraction, Color color)
		{
			this.label = label;
			this.caption = caption;
			this.fraction = fraction;
			this.color = color;
		}

		@Override
		int height(Graphics2D g, int width)
		{
			g.setFont(OverlayTheme.smallFont());
			return g.getFontMetrics().getHeight() + BAR_HEIGHT + 2;
		}

		@Override
		void draw(Graphics2D g, int x, int y, int width)
		{
			g.setFont(OverlayTheme.smallFont());
			final FontMetrics metrics = g.getFontMetrics();
			OverlayTheme.keyValue(g, x, y, width, label, OverlayTheme.TEXT,
				caption, OverlayTheme.MUTED);
			OverlayTheme.bar(g, x, y + metrics.getHeight() + 1, width, BAR_HEIGHT, fraction, color);
		}

		@Override
		int minimumWidth(Graphics2D g)
		{
			g.setFont(OverlayTheme.smallFont());
			return g.getFontMetrics().stringWidth(label) + 40;
		}
	}

	/** Total height of a stack of rows, including the gaps between them. */
	static int stackHeight(Graphics2D g, List<OverlayRow> rows, int width)
	{
		int total = 0;
		for (OverlayRow row : rows)
		{
			total += row.height(g, width) + OverlayTheme.ROW_GAP;
		}
		return rows.isEmpty() ? 0 : total - OverlayTheme.ROW_GAP;
	}
}
