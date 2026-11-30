package com.vinnyvangogh.groupshopping;

import java.awt.BorderLayout;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/**
 * The sidebar panel: GIM Utilities' old Shopping tab on its own. Swing thread only. Without GIM Utilities answering
 * it shows one card saying so, since lists reach the group only through GIM's party.
 */
final class ShoppingPanel extends PluginPanel
{
	static final String NEEDS_GIM = "Group Shopping shares lists through GIM Utilities. It needs the GIM Utilities"
		+ " update that adds Group Shopping support (coming to the Plugin Hub soon). Once you have it, turn GIM"
		+ " Utilities on and join your group's sync.";

	private final ShoppingTab tab;
	private final JPanel body = new JPanel();
	private Boolean drewGim;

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

	/** Redraws only when what is shown changed; {@code gim} false shows the GIM card instead. */
	void render(ShoppingTab.View view, boolean gim)
	{
		boolean gimChanged = drewGim == null || drewGim != gim;
		if (!gimChanged && (!gim || !tab.changed(view)))
		{
			return;
		}
		drewGim = gim;
		body.removeAll();
		if (gim)
		{
			tab.draw(body, view);
		}
		else
		{
			body.add(GroupShoppingPanel.heading("GIM Utilities needed"));
			body.add(ShopCards.tabText(NEEDS_GIM, ShopCards.MUTED));
		}
		body.revalidate();
		body.repaint();
	}
}
