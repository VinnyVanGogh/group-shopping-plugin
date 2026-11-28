package com.vinnyvangogh.groupshopping;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.ui.FontManager;

/**
 * One look, shared by every overlay this plugin draws.
 *
 * <p>Several overlays drawn independently become several slightly different
 * panels: a different accent, a different border, a different idea of
 * padding. Every colour, font and primitive lives here instead, so they read
 * as one system on screen rather than as unrelated plugins that happen to be
 * installed together.
 *
 * <p>The idiom is the game's, not the web's: the client's own fonts, a dark
 * ground, a thin warm edge. The accent sits close to RuneLite's brand orange
 * so it does not argue with the client's own chrome.
 */
final class OverlayTheme
{
	private OverlayTheme()
	{
	}

	/**
	 * The panel ground. Translucent, but only just — at a lower alpha,
	 * standing on bright terrain washes the panel out and the muted text
	 * stops being readable. The tokens were never the problem; the ground
	 * not staying put was.
	 */
	static final Color GROUND = new Color(16, 14, 11, 242);
	static final Color GROUND_TOP = new Color(40, 36, 28, 242);
	static final Color EDGE = new Color(93, 82, 58);
	static final Color EDGE_INNER = new Color(10, 9, 7, 180);

	static final Color ACCENT = new Color(224, 138, 30);
	static final Color TEXT = new Color(230, 226, 214);
	static final Color MUTED = new Color(178, 171, 154);

	static final Color GOOD = new Color(76, 195, 128);
	static final Color WARN = new Color(232, 177, 63);
	static final Color BAD = new Color(240, 105, 100);

	static final Color BAR_GROUND = new Color(0, 0, 0, 140);

	static final int PAD = 6;
	static final int ROW_GAP = 2;

	static Font font()
	{
		return FontManager.getRunescapeFont();
	}

	static Font smallFont()
	{
		return FontManager.getRunescapeSmallFont();
	}

	static Font boldFont()
	{
		return FontManager.getRunescapeBoldFont();
	}

	/**
	 * Rendering hints the whole panel is drawn under.
	 *
	 * <p>Antialiasing is off for text on purpose: the game's bitmap fonts are
	 * designed for it and smoothing them makes them look blurred beside the
	 * client's own interface, which is the thing this panel sits next to.
	 */
	static void prepare(Graphics2D g)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
	}

	/** The panel ground and its border, drawn at the origin. */
	static void panel(Graphics2D g, int width, int height)
	{
		g.setPaint(new GradientPaint(0, 0, GROUND_TOP, 0, height, GROUND));
		g.fillRect(0, 0, width, height);

		final Stroke before = g.getStroke();
		g.setStroke(new BasicStroke(1f));
		g.setColor(EDGE_INNER);
		g.drawRect(1, 1, width - 3, height - 3);
		g.setColor(EDGE);
		g.drawRect(0, 0, width - 1, height - 1);
		g.setStroke(before);
	}

	/**
	 * A title with a rule under it. Returns the height consumed, so callers
	 * never hard-code a number that then drifts from this one.
	 */
	static int title(Graphics2D g, int x, int y, int width, String text)
	{
		g.setFont(boldFont());
		final FontMetrics metrics = g.getFontMetrics();
		final int baseline = y + metrics.getAscent();
		shadowed(g, text, x, baseline, ACCENT);

		final int ruleY = baseline + 3;
		g.setColor(EDGE);
		g.drawLine(x, ruleY, x + width, ruleY);
		return (ruleY - y) + 4;
	}

	/**
	 * Text with the game's one-pixel drop shadow.
	 *
	 * <p>Without it, light text over light terrain is unreadable at exactly
	 * the moment the overlay matters. The client does the same thing for the
	 * same reason.
	 */
	static void shadowed(Graphics2D g, String text, int x, int baseline, Color color)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, baseline + 1);
		g.setColor(color);
		g.drawString(text, x, baseline);
	}

	/** A left label and a right value on one line, the label truncated to fit. */
	static void keyValue(Graphics2D g, int x, int y, int width,
		String left, Color leftColor, String right, Color rightColor)
	{
		final FontMetrics metrics = g.getFontMetrics();
		final int baseline = y + metrics.getAscent();
		final int rightWidth = right == null || right.isEmpty() ? 0 : metrics.stringWidth(right);
		final int room = width - (rightWidth == 0 ? 0 : rightWidth + 6);

		shadowed(g, truncate(metrics, left, room), x, baseline, leftColor);
		if (rightWidth > 0)
		{
			shadowed(g, right, x + width - rightWidth, baseline, rightColor);
		}
	}

	/** A filled progress bar. {@code fraction} is clamped to 0..1. */
	static void bar(Graphics2D g, int x, int y, int width, int height, double fraction, Color color)
	{
		final double clamped = Math.max(0, Math.min(1, fraction));
		final int filled = (int) Math.round((width - 2) * clamped);

		g.setColor(BAR_GROUND);
		g.fillRect(x, y, width, height);
		g.setColor(color);
		g.fillRect(x + 1, y + 1, filled, height - 2);
		g.setColor(EDGE_INNER);
		g.drawRect(x, y, width - 1, height - 1);
	}

	/** {@code text} shortened with an ellipsis until it fits in {@code room}. */
	static String truncate(FontMetrics metrics, String text, int room)
	{
		if (text == null || text.isEmpty() || metrics.stringWidth(text) <= room)
		{
			return text == null ? "" : text;
		}

		final String ellipsis = "...";
		final int allowance = room - metrics.stringWidth(ellipsis);
		if (allowance <= 0)
		{
			return "";
		}

		int end = text.length();
		while (end > 0 && metrics.stringWidth(text.substring(0, end)) > allowance)
		{
			end--;
		}
		return text.substring(0, end) + ellipsis;
	}

	/** Greedy word wrap. Words longer than the line are left to overhang. */
	static List<String> wrap(FontMetrics metrics, String text, int width)
	{
		final List<String> lines = new ArrayList<>();
		if (text == null || text.isEmpty())
		{
			return lines;
		}

		StringBuilder line = new StringBuilder();
		for (String word : text.split(" "))
		{
			final String candidate = line.length() == 0 ? word : line + " " + word;
			if (metrics.stringWidth(candidate) <= width || line.length() == 0)
			{
				line.setLength(0);
				line.append(candidate);
			}
			else
			{
				lines.add(line.toString());
				line.setLength(0);
				line.append(word);
			}
		}
		if (line.length() > 0)
		{
			lines.add(line.toString());
		}
		return lines;
	}
}
