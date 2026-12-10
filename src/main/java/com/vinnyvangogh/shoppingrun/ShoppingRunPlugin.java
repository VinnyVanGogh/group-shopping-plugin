package com.vinnyvangogh.shoppingrun;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.config.RuneScapeProfile;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.OverlayMenuClicked;
import net.runelite.client.events.PartyChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.party.PartyDataService;
import net.runelite.client.party.PartyDataType;
import net.runelite.client.party.PartyMember;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.WSClient;
import net.runelite.client.party.messages.UserSync;
import net.runelite.http.api.item.ItemPrice;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;

/**
 * Shopping Run: solo and group shopping lists, quest presets, requests, "Path to" through Shortest Path, the path
 * stop card and the shop alert. A complete plugin on its own: it keeps its lists in its own config group
 * ({@link ShoppingStore}), shares group lists over its own RuneLite Party message ({@link VvgGroupShoppingMessage})
 * once the player has joined a party themselves, and answers other plugins through its public API
 * ({@link ShoppingApi}).
 */
@Slf4j
@PluginDescriptor(
	name = "Shopping Run",
	// Frozen for Plugin Hub identity; must equal the manifest file name.
	internalName = "shopping-run",
	description = "Shopping lists for yourself or your party, with requests, quest presets and Path to stops",
	tags = {"shopping", "group", "ironman", "requests", "path", "party", "quest"}
)
public class ShoppingRunPlugin extends Plugin
{
	/** Sent in {@code started}. */
	static final String VERSION = "2.0.0";
	private static final String NAME = "Shopping Run";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ShoppingRunConfig config;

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
	private PartyService partyService;

	@Inject
	private WSClient wsClient;

	@Inject
	private PartyDataService partyDataService;

	@Inject
	private Gson gson;

	@Inject
	private ScheduledExecutorService executor;

	/** Bank tiles for "Path to" an item in a bank; read once. */
	private final List<ItemPaths.Stop> banks = ItemPaths.loadBanks();
	private volatile ShoppingService service;
	private volatile PathSession paths;
	private volatile PathStopPlan pathPlan;
	private volatile WorldPoint here;
	private WorldPoint drawnFrom;
	private PathStopOverlay pathOverlay;
	private ShoppingPanel panel;
	private volatile SidebarButton sidebar;

	@Provides
	ShoppingRunConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ShoppingRunConfig.class);
	}

	@Override
	protected void startUp()
	{
		migrateConfig();
		wsClient.registerMessage(VvgGroupShoppingMessage.class);
		// Party members' names only travel while some plugin asks for them; without the Party plugin, that is us.
		partyDataService.subscribe(this, PartyDataType.CHARACTER_NAME);
		ShoppingStore store = new ShoppingStore(new ShoppingStore.Prefs()
		{
			@Override
			public String get(String profile, String key)
			{
				return configManager.getConfiguration(ShoppingRunConfig.GROUP, profile, key);
			}

			@Override
			public void set(String profile, String key, String value)
			{
				configManager.setConfiguration(ShoppingRunConfig.GROUP, profile, key, value);
			}
		});
		ShoppingService s = new ShoppingService(gson, out(), store);
		service = s;
		// Shortest Path is reached only through RuneLite's own PluginMessage: no reflection, no dependency.
		paths = new PathSession(new ShortestPathBridge(pluginManager::getPlugins,
			p -> p instanceof Plugin && pluginManager.isPluginEnabled((Plugin) p),
			ShortestPathBridge.clientThreadEventPoster(clientThread::invoke, eventBus::post)));
		pathOverlay = new PathStopOverlay(config, () -> pathPlan);
		overlayManager.add(pathOverlay);
		ShoppingTab tab = new ShoppingTab(actions(), itemManager, this::redraw);
		panel = new ShoppingPanel(tab);
		sidebar = new SidebarButton(clientToolbar, NAME, icon(), panel);
		sidebar.apply(config.sidebarPosition());
		executor.execute(s::load);
		clientThread.invoke(() -> openProfile(s));
		eventBus.post(ShoppingApi.message(ShoppingApi.NAMESPACE, ShoppingApi.STARTED, ShoppingApi.started(VERSION)));
		eventBus.post(ShoppingApi.message(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.STARTED,
			ShoppingApi.started(VERSION)));
		redraw();
	}

	@Override
	protected void shutDown()
	{
		ShoppingService s = service;
		service = null;
		if (s != null)
		{
			s.save();
			eventBus.post(ShoppingApi.message(ShoppingApi.NAMESPACE, ShoppingApi.STOPPING, ShoppingApi.stopping()));
			eventBus.post(ShoppingApi.message(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.STOPPING,
				ShoppingApi.stopping()));
		}
		wsClient.unregisterMessage(VvgGroupShoppingMessage.class);
		partyDataService.unsubscribe(this, PartyDataType.values());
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
		if (sidebar != null)
		{
			sidebar.remove();
			sidebar = null;
		}
		panel = null;
	}

	/** Copies keys once from the previous config group, then older Shopping settings read-only. */
	private void migrateConfig()
	{
		ConfigMigration.migrateGroup(ConfigMigration.OLD_GROUP, ShoppingRunConfig.GROUP, new ConfigMigration.Store()
		{
			@Override
			public List<String> globalKeys(String group)
			{
				String prefix = group + ".";
				List<String> keys = new ArrayList<>();
				List<String> found = configManager.getConfigurationKeys(prefix);
				if (found != null)
				{
					for (String whole : found)
					{
						if (whole != null && whole.startsWith(prefix))
						{
							keys.add(whole.substring(prefix.length()));
						}
					}
				}
				return keys;
			}

			@Override
			public String getGlobal(String group, String key)
			{
				return configManager.getConfiguration(group, key);
			}

			@Override
			public void setGlobal(String group, String key, String value)
			{
				configManager.setConfiguration(group, key, value);
			}

			@Override
			public List<String> profiles()
			{
				List<String> out = new ArrayList<>();
				List<RuneScapeProfile> rs = configManager.getRSProfiles();
				if (rs != null)
				{
					for (RuneScapeProfile p : rs)
					{
						if (p != null && p.getKey() != null)
						{
							out.add(p.getKey());
						}
					}
				}
				return out;
			}

			@Override
			public List<String> profileKeys(String group, String profile)
			{
				List<String> found = configManager.getRSProfileConfigurationKeys(group, profile, "");
				return found == null ? new ArrayList<>() : found;
			}

			@Override
			public String getProfile(String group, String profile, String key)
			{
				return configManager.getConfiguration(group, profile, key);
			}

			@Override
			public void setProfile(String group, String profile, String key, String value)
			{
				configManager.setConfiguration(group, profile, key, value);
			}
		});
		ConfigMigration.copy(ConfigMigration.KEYS,
			k -> configManager.getConfiguration(ConfigMigration.GIM_GROUP, k),
			k -> configManager.getConfiguration(ShoppingRunConfig.GROUP, k),
			(k, v) -> configManager.setConfiguration(ShoppingRunConfig.GROUP, k, v));
	}

	/** Client thread: the logged-in character's book, then the one-time import if it has not run for them. */
	private void openProfile(ShoppingService s)
	{
		if (s != service)
		{
			return;
		}
		s.openProfile(configManager.getRSProfileKey());
		askForImport(s);
	}

	/** Asks for older saved lists; the answer (if any plugin still holds some) arrives as a {@code restore}. */
	private void askForImport(ShoppingService s)
	{
		if (s.wantsImport())
		{
			eventBus.post(ShoppingApi.message(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.LEGACY_READY,
				ShoppingApi.legacyReady(VERSION)));
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (!ShoppingRunConfig.GROUP.equals(e.getGroup())
			|| !ShoppingRunConfig.KEY_SIDEBAR_POSITION.equals(e.getKey()))
		{
			return;
		}
		SidebarButton sb = sidebar;
		if (sb != null)
		{
			SwingUtilities.invokeLater(() -> sb.apply(config.sidebarPosition()));
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged e)
	{
		ShoppingService s = service;
		if (s != null)
		{
			clientThread.invokeLater(() -> openProfile(s));
		}
	}

	// ---- The party ----

	@Subscribe
	public void onVvgGroupShoppingMessage(VvgGroupShoppingMessage m)
	{
		ShoppingService s = service;
		PartyMember local = partyService.getLocalMember();
		if (s == null || local != null && local.getMemberId() == m.getMemberId())
		{
			return;
		}
		PartyMember from = partyService.getMemberById(m.getMemberId());
		String name = from == null ? null : from.getDisplayName();
		String payload = m.getPayload();
		// The party posts on its own thread: hop to the client thread.
		clientThread.invokeLater(() ->
		{
			if (s == service)
			{
				s.party(name, payload);
			}
		});
	}

	/** Someone joined and asked for everyone's state: they get every group list. */
	@Subscribe
	public void onUserSync(UserSync e)
	{
		resend();
	}

	@Subscribe
	public void onPartyChanged(PartyChanged e)
	{
		resend();
	}

	private void resend()
	{
		ShoppingService s = service;
		if (s != null)
		{
			clientThread.invokeLater(s::joined);
		}
	}

	/** The party's names as RuneLite knows them; members whose name has not arrived yet are left out. */
	private List<String> partyNames()
	{
		List<String> names = new ArrayList<>();
		if (!partyService.isInParty())
		{
			return names;
		}
		for (PartyMember m : partyService.getMembers())
		{
			String n = m.getDisplayName();
			if (n != null && !n.isEmpty())
			{
				names.add(n);
			}
		}
		return names;
	}

	// ---- The public API ----

	@Subscribe
	public void onPluginMessage(PluginMessage m)
	{
		ShoppingService s = service;
		ShoppingApi.Kind kind = ShoppingApi.kind(m);
		if (s == null || kind == ShoppingApi.Kind.IGNORE)
		{
			return;
		}
		Map<String, Object> data = new HashMap<>(m.getData());
		String name = m.getName();
		String namespace = ShoppingApi.replyNamespace(m.getNamespace());
		// The bus posts on the caller's thread (client, executor or Swing): hop to the client thread.
		clientThread.invokeLater(() ->
		{
			if (s != service)
			{
				return;
			}
			if (kind == ShoppingApi.Kind.LEGACY)
			{
				legacy(s, name, data);
				return;
			}
			switch (name)
			{
				case ShoppingApi.HELLO:
					eventBus.post(ShoppingApi.message(namespace, ShoppingApi.STARTED, ShoppingApi.started(VERSION)));
					break;
				case ShoppingApi.OPEN:
					SidebarButton sb = sidebar;
					NavigationButton b = sb == null ? null : sb.current();
					if (b != null)
					{
						SwingUtilities.invokeLater(() -> clientToolbar.openPanel(b));
					}
					break;
				default:
					s.api(namespace, name, data);
					redraw();
					break;
			}
		});
	}

	/** The one-time import: older saved lists, read once and merged; nothing is said in game. */
	private void legacy(ShoppingService s, String name, Map<String, Object> data)
	{
		if (ShoppingApi.LEGACY_HELLO.equals(name))
		{
			askForImport(s);
		}
		else if (ShoppingApi.LEGACY_RESTORE.equals(name) && s.importLegacy(ShoppingApi.legacyRestore(data)))
		{
			eventBus.post(ShoppingApi.message(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.LEGACY_BYE,
				ShoppingApi.legacyBye()));
		}
	}

	// ---- The game ----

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
		s.banners(config.requestBanners());
		s.group(me == null ? "" : me.getName(), partyService.isInParty(), partyNames());
		s.tick(game, here, this::tell, config.shoppingShopAlert());
		if (ItemPaths.movedFar(drawnFrom, here))
		{
			drawnFrom = here;
			redraw();
		}
	}

	/** This player's bank, inventory and worn items: what the lists count as already held. */
	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		ShoppingService s = service;
		String where = where(e.getContainerId());
		if (s == null || where == null)
		{
			return;
		}
		s.holding(where, counts(e.getItemContainer()));
	}

	/** The bank interface opening: once per open, the lists are checked again against what the bank now holds. */
	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		ShoppingService s = service;
		if (s != null && e.getGroupId() == InterfaceID.BANKMAIN)
		{
			s.bankOpened();
		}
	}

	static String where(int containerId)
	{
		switch (containerId)
		{
			case InventoryID.BANK:
				return ShoppingService.BANK;
			case InventoryID.INV:
				return "Inventory";
			case InventoryID.WORN:
				return "Worn";
			default:
				return null;
		}
	}

	private Map<Integer, Integer> counts(ItemContainer c)
	{
		Map<Integer, Integer> out = new LinkedHashMap<>();
		if (c == null)
		{
			return out;
		}
		for (Item i : c.getItems())
		{
			if (i.getId() > 0 && i.getQuantity() > 0)
			{
				out.merge(itemManager.canonicalize(i.getId()), i.getQuantity(),
					(a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
			}
		}
		return out;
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

	/** Where the service sends things. */
	private ShoppingService.Out out()
	{
		return new ShoppingService.Out()
		{
			@Override
			public void party(String payload)
			{
				if (partyService.isInParty())
				{
					partyService.send(new VvgGroupShoppingMessage(payload));
				}
			}

			@Override
			public void api(String namespace, String name, Map<String, Object> data)
			{
				eventBus.post(ShoppingApi.message(namespace, name, data));
			}

			@Override
			public void banner(String text)
			{
				clientThread.invoke(() -> tell(text));
			}

			@Override
			public void changed()
			{
				redraw();
			}
		};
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
		SwingUtilities.invokeLater(() -> p.render(view));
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
				Map<Integer, Integer> items, boolean solo)
			{
				ShoppingService s = service;
				return s != null && s.addShoppingList(name, preset, picks, members, items, solo);
			}

			@Override
			public boolean shareList(String id)
			{
				ShoppingService s = service;
				return s != null && s.shareShoppingList(id);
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
				String mine = configManager.getRSProfileConfiguration(ShoppingRunConfig.GROUP,
					ConfigMigration.KEY_OPEN);
				// The older per-character value, read-only, until this plugin saves its own.
				return mine != null ? mine
					: configManager.getRSProfileConfiguration(ConfigMigration.GIM_GROUP, ConfigMigration.KEY_OPEN);
			}

			@Override
			public void saveOpenLists(String keys)
			{
				if (keys == null)
				{
					configManager.unsetRSProfileConfiguration(ShoppingRunConfig.GROUP, ConfigMigration.KEY_OPEN);
				}
				else
				{
					configManager.setRSProfileConfiguration(ShoppingRunConfig.GROUP, ConfigMigration.KEY_OPEN,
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

	/** The sidebar mark: the packaged icon.png (same art as the Plugin Hub listing), scaled to 16x16. */
	static BufferedImage icon()
	{
		return ImageUtil.resizeImage(ImageUtil.loadImageResource(ShoppingRunPlugin.class, "icon.png"), 16, 16);
	}
}
