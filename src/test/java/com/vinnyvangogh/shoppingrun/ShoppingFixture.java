package com.vinnyvangogh.groupshopping;

import com.vinnyvangogh.testkit.ui.SwingDriver;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.AsyncBufferedImage;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The real {@link ShoppingPanel} with nothing of the game behind it, from GIM's {@code GimPanelFixture#shoppingScene}:
 * the Board's "cox" list and the 1 Defence Ancient Magicks preset (2026-11-14). Names are made up.
 */
final class ShoppingFixture
{
	static final int PANEL_WIDTH = PluginPanel.PANEL_WIDTH;
	static final String SELF = "Ember Fox";
	static final String MOSS = "Moss Kettle";
	static final int SHARK = 385;
	static final int COAL = 453;
	static final int PRAYER_POT_4 = 2434;
	static final int SUPER_RESTORE_4 = 3024;
	static final int DRAGON_WARHAMMER = 13576;
	static final int LOBSTER = 379;
	private static final long MIN = 60_000L;

	private static final Map<Integer, String> NAMES = new HashMap<>();

	static
	{
		NAMES.put(SHARK, "Shark");
		NAMES.put(COAL, "Coal");
		NAMES.put(PRAYER_POT_4, "Prayer potion(4)");
		NAMES.put(SUPER_RESTORE_4, "Super restore(4)");
		NAMES.put(DRAGON_WARHAMMER, "Dragon warhammer");
		NAMES.put(LOBSTER, "Lobster");
	}

	static String name(int id)
	{
		return NAMES.getOrDefault(id, "item " + id);
	}

	/** Records what the tab asked for; {@code openLists} is the saved fold state. */
	static final class Recorder implements ShoppingTab.Actions
	{
		String openLists;

		@Override
		public boolean addList(String name, String preset, List<String> picks, List<String> members,
			Map<Integer, Integer> items, boolean solo)
		{
			return true;
		}

		@Override
		public boolean shareList(String id)
		{
			return true;
		}

		@Override
		public boolean renameList(String id, String name)
		{
			return true;
		}

		@Override
		public boolean removeList(String id)
		{
			return true;
		}

		@Override
		public void searchItems(String query, Consumer<List<ShoppingTab.Hit>> done)
		{
			done.accept(Collections.singletonList(new ShoppingTab.Hit(954, "Rope")));
		}

		@Override
		public boolean addRequest(String name, Map<Integer, Integer> items)
		{
			return true;
		}

		@Override
		public boolean renameRequest(String id, String name)
		{
			return true;
		}

		@Override
		public boolean removeRequest(String id)
		{
			return true;
		}

		@Override
		public boolean closeRequest(String id)
		{
			return true;
		}

		@Override
		public boolean closeRequestItem(String id, int itemId)
		{
			return true;
		}

		@Override
		public boolean claimRequest(String id, int itemId, boolean claimed)
		{
			return true;
		}

		@Override
		public String openLists()
		{
			return openLists;
		}

		@Override
		public void saveOpenLists(String keys)
		{
			openLists = keys;
		}

		@Override
		public String pathTo(ItemPaths.Target why, ItemPaths.Stop to)
		{
			return "";
		}

		@Override
		public String clearPath()
		{
			return "";
		}
	}

	final Recorder actions = new Recorder();
	ShoppingPanel panel;
	SwingDriver ui;

	/** Shows {@code view} in a fresh panel. EDT. */
	ShoppingFixture show(ShoppingTab.View view)
	{
		ShoppingTab tab = new ShoppingTab(actions, items(), () -> panel.render(view));
		panel = new ShoppingPanel(tab);
		panel.render(view);
		ui = new SwingDriver(panel);
		ui.layout(PANEL_WIDTH);
		return this;
	}

	private static ItemManager items()
	{
		ItemManager items = mock(ItemManager.class);
		when(items.getImage(anyInt(), anyInt(), anyBoolean())).thenAnswer(inv -> placeholder());
		when(items.getImage(anyInt())).thenAnswer(inv -> placeholder());
		return items;
	}

	private static AsyncBufferedImage placeholder()
	{
		return new AsyncBufferedImage(null, 36, 32, BufferedImage.TYPE_INT_ARGB);
	}

	private static Map<Integer, Integer> items(int... idQty)
	{
		Map<Integer, Integer> m = new LinkedHashMap<>();
		for (int i = 0; i < idQty.length; i += 2)
		{
			m.put(idQty[i], idQty[i + 1]);
		}
		return m;
	}

	/** A custom "cox" list for two (coal done), the "Ancient Magicks" preset, and one request of Moss's. */
	static ShoppingTab.View shoppingScene()
	{
		return shoppingScene(true);
	}

	/** The same scene in a party ({@code syncing}) or out of one, plus a solo list of this player's own. */
	static ShoppingTab.View shoppingScene(boolean syncing)
	{
		return shoppingScene(syncing, "cox", MOSS);
	}

	/** The scene with the first list called {@code coxName} and one more party member, {@code extraMember}. */
	static ShoppingTab.View shoppingScene(boolean syncing, String coxName, String extraMember)
	{
		long now = System.currentTimeMillis();
		com.google.gson.Gson gson = new com.google.gson.Gson();
		Map<Integer, Integer> cox = items(DRAGON_WARHAMMER, 1, SHARK, 20, PRAYER_POT_4, 10, SUPER_RESTORE_4, 8,
			COAL, 5);
		List<ShoppingList> lists = new java.util.ArrayList<>(Arrays.asList(
			ShoppingList.create(coxName, "", Collections.emptyList(), Arrays.asList(SELF, MOSS), cox, MOSS,
				now - 2 * MIN),
			ShoppingList.create("Ancient Magicks", "ancient-magicks", Collections.emptyList(),
				Collections.singletonList(SELF), Collections.emptyMap(), MOSS, now - 5 * MIN)));
		if (!syncing)
		{
			lists.add(ShoppingList.createSolo("My errands", "", Collections.emptyList(), items(LOBSTER, 4), SELF,
				now - MIN));
		}
		Map<String, Map<Integer, Long>> held = new LinkedHashMap<>();
		Map<Integer, Long> mine = new LinkedHashMap<>();
		mine.put(SHARK, 12L);
		mine.put(COAL, 5L);
		Map<Integer, Long> moss = new LinkedHashMap<>();
		moss.put(PRAYER_POT_4, 10L);
		moss.put(COAL, 5L);
		held.put(SELF, mine);
		held.put(MOSS, moss);
		ShopAllocation.Holdings holdings = new ShopAllocation.Holdings(held, Collections.emptyMap());
		QuestProgress none = QuestProgress.of(Collections.emptyList(), Collections.emptyList());
		ShopPresets presets = ShopPresets.load(gson);
		ShoppingBoard.Inputs in = new ShoppingBoard.Inputs(QuestData.load(gson), presets,
			member -> none, holdings, id -> true, ShoppingFixture::name,
			new ShopSources.Viewer(Collections.emptyMap(), none));
		RequestList ask = RequestList.create("", items(SHARK, 50, LOBSTER, 30), MOSS, now - 10 * MIN);
		List<RequestBoard.Card> requests = Collections.singletonList(
			RequestBoard.card(ask, Collections.emptyList(), holdings, ShoppingFixture::name));
		return new ShoppingTab.View(ShoppingBoard.of(lists, in), presets.presets(),
			syncing ? (MOSS.equals(extraMember) ? Arrays.asList(SELF, MOSS) : Arrays.asList(SELF, MOSS, extraMember)) : Collections.singletonList(SELF), Collections.emptyList(), true,
			syncing, requests, SELF, null, "");
	}
}
