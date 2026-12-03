package com.vinnyvangogh.groupshopping;

import java.awt.Graphics;
import java.awt.Insets;
import javax.swing.JTextField;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/** A text field that shows grey placeholder text while it is empty, so a field needs no label to say what it is for. */
final class HintField extends JTextField
{
	private final String hint;

	HintField(String hint)
	{
		this.hint = hint;
		setFont(FontManager.getRunescapeFont());
		setToolTipText(hint);
	}

	String hint()
	{
		return hint;
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		super.paintComponent(g);
		if (!getText().isEmpty())
		{
			return;
		}
		Insets in = getInsets();
		g.setFont(getFont());
		g.setColor(ColorScheme.MEDIUM_GRAY_COLOR);
		int y = in.top + (getHeight() - in.top - in.bottom + g.getFontMetrics().getAscent()
			- g.getFontMetrics().getDescent()) / 2;
		g.drawString(hint, in.left, y);
	}
}
