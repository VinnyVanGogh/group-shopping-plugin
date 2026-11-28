package com.vinnyvangogh.groupshopping;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ComponentConstants;

/**
 * The panel overlay for Group Shopping.
 *
 * <p>This runs <b>every frame</b>. It reads the snapshot the plugin published
 * on the last game tick and renders it. It computes nothing: no scene scans,
 * no lookups, no allocation beyond the row list. Anything expensive belongs in
 * the plugin's tick handler, where it happens 50 times a second less often.
 */
class GroupShoppingOverlay extends Overlay
{
	private static final int DEFAULT_WIDTH = 140;

	private final GroupShoppingPlugin plugin;
	private final GroupShoppingConfig config;

	@Inject
	GroupShoppingOverlay(GroupShoppingPlugin plugin, GroupShoppingConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		// Makes the panel draggable and its position remembered between
		// sessions, which users expect of every RuneLite panel.
		setResizable(true);
		setPreferredSize(new Dimension(DEFAULT_WIDTH, 0));
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		if (!config.enabled())
		{
			return null;
		}

		final List<OverlayRow> rows = rows();
		if (rows.isEmpty())
		{
			// Returning null draws nothing at all, rather than an empty
			// bordered box hanging on screen with nothing in it.
			return null;
		}

		OverlayTheme.prepare(g);

		final int width = getPreferredSize() != null
			? Math.max(getPreferredSize().width, ComponentConstants.STANDARD_WIDTH)
			: DEFAULT_WIDTH;
		final int inner = width - OverlayTheme.PAD * 2;
		final int height = OverlayRow.stackHeight(g, rows, inner) + OverlayTheme.PAD * 2;

		OverlayTheme.panel(g, width, height);

		int y = OverlayTheme.PAD;
		for (OverlayRow row : rows)
		{
			row.draw(g, OverlayTheme.PAD, y, inner);
			y += row.height(g, inner) + OverlayTheme.ROW_GAP;
		}

		return new Dimension(width, height);
	}

	/**
	 * What this overlay is saying, as rows.
	 *
	 * <p>Everything this reads should already be decided — a field the plugin
	 * replaced on the last tick. If this method has to work anything out, the
	 * work is in the wrong place.
	 */
	private List<OverlayRow> rows()
	{
		final List<OverlayRow> rows = new ArrayList<>();
		// rows.add(OverlayRow.header("Group Shopping"));
		// rows.add(OverlayRow.line("Label", "value", OverlayTheme.TEXT, OverlayTheme.ACCENT));
		return rows;
	}
}
