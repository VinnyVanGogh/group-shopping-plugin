package com.vinnyvangogh.groupshopping;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.OverlayMenuClicked;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.http.api.item.ItemPrice;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;

/**
 * Group Shopping: GIM Utilities' Shopping tab as its own plugin. Shared shopping lists, quest presets, requests,
 * "Path to" through Shortest Path, the path stop card and the shop alert. GIM Utilities stays the group's transport
 * and memory ({@link ShoppingBridge}); this plugin never joins a party or writes a file of its own.
 */
@Slf4j
@PluginDescriptor(
	name = "Group Shopping",
	// Frozen like the config group.
	internalName = "group-shopping",
	description = "Shared shopping lists, requests and Path to stops for your group (needs GIM Utilities)",
	tags = {"shopping", "group", "ironman", "gim", "requests", "path"}
)
public class GroupShoppingPlugin extends Plugin
{
	/** Sent in {@code ready}. */
	static final String VERSION = "1.0.0";
	private static final String NAME = "Group Shopping";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private GroupShoppingConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private PluginManager pluginManager;

	@Inject
	private EventBus eventBus;

	@Inject
	private Gson gson;

	@Inject
	private ScheduledExecutorService executor;

	/** Bank tiles for "Path to" an item in group storage; read once. */
	private final List<ItemPaths.Stop> banks = ItemPaths.loadBanks();
	private volatile ShoppingService service;
	private volatile PathSession paths;
	private volatile PathStopPlan pathPlan;
	private volatile WorldPoint here;
	private WorldPoint drawnFrom;
	private PathStopOverlay pathOverlay;
	private ShoppingPanel panel;
	private NavigationButton navButton;

	@Provides
	GroupShoppingConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GroupShoppingConfig.class);
	}

	@Override
	protected void startUp()
	{
		migrateConfig();
		ShoppingBridge bridge = new ShoppingBridge(eventBus::post);
		ShoppingService s = new ShoppingService(gson, bridge, this::redraw);
		service = s;
		// Shortest Path is reached only through RuneLite's own PluginMessage: no reflection, no dependency.
		paths = new PathSession(new ShortestPathBridge(pluginManager::getPlugins,
			p -> p instanceof Plugin && pluginManager.isPluginEnabled((Plugin) p),
			ShortestPathBridge.clientThreadEventPoster(clientThread::invoke, eventBus::post)));
		pathOverlay = new PathStopOverlay(config, () -> pathPlan);
		overlayManager.add(pathOverlay);
		ShoppingTab tab = new ShoppingTab(actions(), itemManager, this::redraw);
		panel = new ShoppingPanel(tab);
		navButton = NavigationButton.builder()
			.tooltip(NAME)
			.icon(icon())
			.priority(10)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		executor.execute(s::load);
		// GIM may already be running: say we are here; it answers with a snapshot and the saved lists.
		s.hello();
		redraw();
	}

	@Override
	protected void shutDown()
	{
		ShoppingService s = service;
		service = null;
		if (s != null)
		{
			new ShoppingBridge(eventBus::post).send(ShoppingBridge.BYE, ShoppingBridge.bye());
		}
		// Turning the plugin off takes its path with it.
		PathSession p = paths;
		paths = null;
		pathPlan = null;
		if (p != null)
		{
			p.stop();
		}
		if (pathOverlay != null)
		{
			overlayManager.remove(pathOverlay);
			pathOverlay = null;
		}
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}
		panel = null;
	}

	/** GIM Utilities' Shopping settings, copied in once and only read (contract "Config migration"). */
	private void migrateConfig()
	{
		ConfigMigration.copy(ConfigMigration.KEYS,
			k -> configManager.getConfiguration(ConfigMigration.GIM_GROUP, k),
			k -> configManager.getConfiguration(GroupShoppingConfig.GROUP, k),
			(k, v) -> configManager.setConfiguration(GroupShoppingConfig.GROUP, k, v));
	}

	@Subscribe
	public void onPluginMessage(PluginMessage m)
	{
		ShoppingService s = service;
		if (s == null || !ShoppingBridge.fromGim(m))
		{
			return;
		}
		Map<String, Object> data = new HashMap<>(m.getData());
		// The bus posts on GIM's thread (client, executor or Swing): hop to the client thread.
		clientThread.invokeLater(() -> handle(s, m.getName(), data));
	}

	private void handle(ShoppingService s, String name, Map<String, Object> data)
	{
		if (s != service)
		{
			return;
		}
		switch (name)
		{
			case ShoppingBridge.HELLO:
				s.hello();
				break;
			case ShoppingBridge.SNAPSHOT:
				s.snapshot(ShoppingBridge.snapshot(data));
				break;
			case ShoppingBridge.PARTY:
				String payload = ShoppingBridge.payload(data);
				if (payload != null)
				{
					s.party(ShoppingBridge.string(data.get("member")), payload);
				}
				break;
			case ShoppingBridge.JOINED:
				s.joined();
				break;
			case ShoppingBridge.RESTORE:
				s.restore(ShoppingBridge.cache(data));
				break;
			case ShoppingBridge.ADD:
				ShoppingBridge.Add a = ShoppingBridge.add(data);
				if (a != null)
				{
					s.add(a);
				}
				break;
			case ShoppingBridge.OPEN:
				NavigationButton b = navButton;
				if (b != null)
				{
					SwingUtilities.invokeLater(() -> clientToolbar.openPanel(b));
				}
				break;
			case ShoppingBridge.BYE:
				s.gimStopped();
				break;
			default:
				break;
		}
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		ShoppingService s = service;
		if (s == null)
		{
			return;
		}
		Player me = client.getLocalPlayer();
		here = me == null ? null : me.getWorldLocation();
		s.tick(game, here, this::tell, config.shoppingShopAlert());
		if (ItemPaths.movedFar(drawnFrom, here))
		{
			drawnFrom = here;
			redraw();
		}
	}

	@Subscribe
	public void onOverlayMenuClicked(OverlayMenuClicked click)
	{
		PathStopOverlay o = pathOverlay;
		if (o != null && o.stops(click))
		{
			stopPath();
		}
	}

	/** The panel's "Stop path" and the Path to card's right-click: one stop, what it said. */
	private String stopPath()
	{
		PathSession s = paths;
		String said = s == null ? "" : s.stop();
		redraw();
		return said;
	}

	/** Rebuilds the view and hands it to the panel. Any thread. */
	private void redraw()
	{
		ShoppingService s = service;
		ShoppingPanel p = panel;
		if (s == null || p == null)
		{
			return;
		}
		ShoppingTab.View view = view(s);
		boolean gim = s.connected();
		SwingUtilities.invokeLater(() -> p.render(view, gim));
	}

	private ShoppingTab.View view(ShoppingService s)
	{
		ShoppingSync shop = s.shopping();
		ShoppingBoard.Inputs in = s.inputs();
		List<ShoppingBoard.Card> cards = ShoppingBoard.of(shop.active(), in);
		List<RequestBoard.Card> requests = s.requestCards();
		ItemPaths.Planner planner = ItemPaths.Planner.of(in, banks, here);
		// The path goes when its item is done, its list removed or its request closed.
		PathSession ps = paths;
		if (ps != null)
		{
			ps.recheck(t -> ItemPaths.forTarget(t, cards, requests, planner));
			pathPlan = PathStopPlan.of(ps.activeTarget(), ps.activeStop(), cards, requests, planner);
		}
		return new ShoppingTab.View(cards, s.presets().presets(), s.members(), shop.history(),
			!s.self().isEmpty(), s.syncing(), requests, s.self(), planner, ps == null ? "" : ps.active());
	}

	private ShoppingTab.Actions actions()
	{
		return new ShoppingTab.Actions()
		{
			@Override
			public boolean addList(String name, String preset, List<String> picks, List<String> members,
				Map<Integer, Integer> items)
			{
				ShoppingService s = service;
				return s != null && s.addShoppingList(name, preset, picks, members, items);
			}

			@Override
			public boolean renameList(String id, String name)
			{
				ShoppingService s = service;
				return s != null && s.renameShoppingList(id, name);
			}

			@Override
			public boolean removeList(String id)
			{
				ShoppingService s = service;
				return s != null && s.removeShoppingList(id);
			}

			@Override
			public void searchItems(String query, Consumer<List<ShoppingTab.Hit>> done)
			{
				clientThread.invokeLater(() ->
				{
					List<ShoppingTab.Hit> hits = new ArrayList<>();
					ShoppingService s = service;
					for (ItemPrice p : itemManager.search(query))
					{
						if (hits.size() >= ShoppingTab.MAX_HITS)
						{
							break;
						}
						if (s != null)
						{
							s.named(p.getId(), p.getName());
						}
						hits.add(new ShoppingTab.Hit(p.getId(), p.getName()));
					}
					done.accept(hits);
				});
			}

			@Override
			public boolean addRequest(String name, Map<Integer, Integer> items)
			{
				ShoppingService s = service;
				return s != null && s.addRequest(name, items);
			}

			@Override
			public boolean renameRequest(String id, String name)
			{
				ShoppingService s = service;
				return s != null && s.renameRequest(id, name);
			}

			@Override
			public boolean removeRequest(String id)
			{
				ShoppingService s = service;
				return s != null && s.removeRequest(id);
			}

			@Override
			public boolean closeRequest(String id)
			{
				ShoppingService s = service;
				return s != null && s.closeRequest(id);
			}

			@Override
			public boolean closeRequestItem(String id, int itemId)
			{
				ShoppingService s = service;
				return s != null && s.closeRequestItem(id, itemId);
			}

			@Override
			public boolean claimRequest(String id, int itemId, boolean claimed)
			{
				ShoppingService s = service;
				return s != null && s.claimRequest(id, itemId, claimed);
			}

			@Override
			public String openLists()
			{
				String mine = configManager.getRSProfileConfiguration(GroupShoppingConfig.GROUP,
					ConfigMigration.KEY_OPEN);
				// GIM's per-character value, read-only, until this plugin saves its own.
				return mine != null ? mine
					: configManager.getRSProfileConfiguration(ConfigMigration.GIM_GROUP, ConfigMigration.KEY_OPEN);
			}

			@Override
			public void saveOpenLists(String keys)
			{
				if (keys == null)
				{
					configManager.unsetRSProfileConfiguration(GroupShoppingConfig.GROUP, ConfigMigration.KEY_OPEN);
				}
				else
				{
					configManager.setRSProfileConfiguration(GroupShoppingConfig.GROUP, ConfigMigration.KEY_OPEN,
						keys);
				}
			}

			@Override
			public String pathTo(ItemPaths.Target why, ItemPaths.Stop to)
			{
				PathSession s = paths;
				String said = s == null ? "" : s.go(why, to, here != null);
				redraw();
				return said;
			}

			@Override
			public String clearPath()
			{
				return stopPath();
			}
		};
	}

	/** What the service reads from the game. Client thread. */
	private final ShoppingService.Game game = new ShoppingService.Game()
	{
		@Override
		public Map<String, Integer> levels()
		{
			Map<String, Integer> levels = new HashMap<>();
			for (Skill skill : Skill.values())
			{
				if (skill != Skill.OVERALL)
				{
					levels.put(skill.getName(), client.getRealSkillLevel(skill));
				}
			}
			return levels;
		}

		@Override
		public QuestProgress quests(Set<String> wanted)
		{
			return QuestStates.read(wanted, q -> q.getState(client));
		}

		@Override
		public ShoppingService.ItemInfo item(int id)
		{
			ItemComposition item = itemManager.getItemComposition(itemManager.canonicalize(id));
			return item == null ? null : new ShoppingService.ItemInfo(item.getName(), item.isTradeable());
		}
	};

	/** Client thread. One game-chat line. */
	private void tell(String text)
	{
		String message = new ChatMessageBuilder()
			.append(ChatColorType.HIGHLIGHT).append(NAME + ": ")
			.append(ChatColorType.NORMAL).append(text)
			.build();
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(message)
			.build());
	}

	/** A small basket mark for the sidebar; the Plugin Hub icon.png is separate. */
	private static BufferedImage icon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setColor(new Color(0xC8A050));
		g.fillRect(2, 6, 12, 8);
		g.setColor(new Color(0x6E5228));
		g.drawRect(2, 6, 11, 7);
		g.drawArc(4, 1, 8, 10, 0, 180);
		g.dispose();
		return img;
	}
}
