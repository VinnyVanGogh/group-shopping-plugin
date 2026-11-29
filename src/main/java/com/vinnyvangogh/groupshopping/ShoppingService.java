package com.vinnyvangogh.groupshopping;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.coords.WorldPoint;

/**
 * Everything the Shopping tab did inside GIM Utilities, minus the party: shared lists and their merge rules
 * ({@link ShoppingSync}), requests and claims, quest progress, the shop alert and auto-closing request items the group
 * holds. GIM supplies who is in the group and what they hold ({@link ShoppingBridge.Snapshot}), carries the payloads
 * this sends, and keeps the saved state.
 *
 * <p>Ported from GIM {@code GroupService}'s "Shopping tab" and "Requests" sections (origin/main 28c1a03). The game is
 * read through {@link Game} so the rules here run in tests without a client.
 */
@Slf4j
final class ShoppingService
{
	/** How often this player's quest progress and levels are re-read (about half a minute). */
	static final int QUEST_INTERVAL_TICKS = 50;
	static final int SHOP_ALERT_INTERVAL_TICKS = 3;
	/** How often the owner's client closes request items the group now holds (about three seconds). */
	static final int SEAL_INTERVAL_TICKS = 5;

	/** What this reads from the game; client thread only. */
	interface Game
	{
		/** Real levels by skill name, Overall left out. */
		Map<String, Integer> levels();

		QuestProgress quests(Set<String> wanted);

		/** An item's name and whether it can change hands; null when unknown. */
		ItemInfo item(int id);
	}

	/** An item's name and tradeability. */
	static final class ItemInfo
	{
		final String name;
		final boolean tradeable;

		ItemInfo(String name, boolean tradeable)
		{
			this.name = name;
			this.tradeable = tradeable;
		}
	}

	private final Gson gson;
	private final ShoppingBridge bridge;
	private final Runnable onChange;
	private final ShopVisits shopVisits = new ShopVisits();
	private final Map<Integer, String> names = new ConcurrentHashMap<>();
	private final Map<Integer, Boolean> tradeable = new ConcurrentHashMap<>();
	private final ShoppingSync shopping;
	private volatile QuestData questData = QuestData.empty();
	private volatile ShopPresets presets = new ShopPresets();
	private volatile ShoppingBridge.Snapshot group = ShoppingBridge.Snapshot.EMPTY;
	private volatile Map<String, Integer> ownLevels = Collections.emptyMap();
	/** GIM answered and has not said bye. */
	private volatile boolean connected;
	/** GIM's saved state arrived: until then a {@code store} could overwrite the lists GIM still holds. */
	private volatile boolean restored;
	private int ticksSinceQuests = QUEST_INTERVAL_TICKS;
	private int ticksSinceShopAlert;
	private int ticksSinceSeal;

	ShoppingService(Gson gson, ShoppingBridge bridge, Runnable onChange)
	{
		this.gson = gson;
		this.bridge = bridge;
		this.onChange = onChange;
		this.shopping = new ShoppingSync(gson, p -> bridge.send(ShoppingBridge.SEND, ShoppingBridge.send(p)), () ->
		{
			store();
			onChange.run();
		});
	}

	/** Executor thread: the bundled quest and preset data. */
	void load()
	{
		questData = QuestData.load(gson);
		presets = ShopPresets.load(gson);
		onChange.run();
	}

	// ---- Messages from GIM; client thread ----

	void hello()
	{
		bridge.send(ShoppingBridge.READY, ShoppingBridge.ready(GroupShoppingPlugin.VERSION));
	}

	void snapshot(ShoppingBridge.Snapshot s)
	{
		connected = true;
		group = s;
		onChange.run();
	}

	void party(String member, String payload)
	{
		if (member.isEmpty() || !ShoppingSync.isShopping(payload))
		{
			return;
		}
		if (shopping.receive(member, payload))
		{
			resolve(shoppingItemIds());
		}
	}

	void joined()
	{
		shopping.resendAll();
	}

	void restore(String cache)
	{
		if (cache != null)
		{
			try
			{
				shopping.fromCache(gson.fromJson(cache, JsonElement.class), System.currentTimeMillis());
			}
			catch (RuntimeException e)
			{
				log.debug("unreadable saved shopping state", e);
			}
		}
		restored = true;
		resolve(shoppingItemIds());
		onChange.run();
	}

	void add(ShoppingBridge.Add a)
	{
		String self = group.self;
		Map<Integer, Integer> one = Collections.singletonMap(a.itemId, a.quantity);
		names.putIfAbsent(a.itemId, a.itemName);
		if (a.list)
		{
			addShoppingList(a.itemName, "", Collections.emptyList(), Collections.singletonList(self), one);
		}
		else
		{
			addRequest(a.itemName, one);
		}
	}

	void gimStopped()
	{
		connected = false;
		group = ShoppingBridge.Snapshot.EMPTY;
		onChange.run();
	}

	/** GIM has answered: without it nothing reaches the group. */
	boolean connected()
	{
		return connected;
	}

	/** Our whole saved state for GIM's cache file, once GIM's own copy has been read. */
	private void store()
	{
		if (restored && connected)
		{
			bridge.send(ShoppingBridge.STORE, ShoppingBridge.store(gson.toJson(shopping.toCache())));
		}
	}

	// ---- Game tick; client thread ----

	void tick(Game game, WorldPoint at, Consumer<String> tell, boolean shopAlert)
	{
		pollQuests(game);
		if (shopAlert)
		{
			shopAlert(at, tell);
		}
		sealRequests();
		if (group.syncing && !group.self.isEmpty())
		{
			shopping.flush(group.self);
		}
		resolveNow(game);
	}

	private void pollQuests(Game game)
	{
		String self = group.self;
		if (++ticksSinceQuests < QUEST_INTERVAL_TICKS || self.isEmpty())
		{
			return;
		}
		ticksSinceQuests = 0;
		ownLevels = game.levels();
		shopping.ownProgress(self, game.quests(QuestStates.wanted(questData)));
		resolve(shoppingItemIds());
	}

	/** "Shop alert": once per approach to a shop selling something still needed. */
	private void shopAlert(WorldPoint at, Consumer<String> tell)
	{
		if (++ticksSinceShopAlert < SHOP_ALERT_INTERVAL_TICKS)
		{
			return;
		}
		ticksSinceShopAlert = 0;
		List<ShoppingList> lists = shopping.active();
		if (at == null || lists.isEmpty())
		{
			return;
		}
		Map<String, List<ShopAllocation.Line>> shops = ShoppingBoard.byShop(ShoppingBoard.of(lists, inputs()));
		for (String name : shopVisits.arrived(at.getX(), at.getY(), at.getPlane(), shops.keySet(), questData))
		{
			tell.accept(name + ": " + ShoppingBoard.describe(shops.get(name)) + ".");
		}
	}

	/**
	 * Only the owner's client writes a request, so it is the one that closes items the group now holds enough of,
	 * and posts "done" (once) when that closes the list.
	 */
	private void sealRequests()
	{
		String self = group.self;
		if (self.isEmpty() || ++ticksSinceSeal < SEAL_INTERVAL_TICKS)
		{
			return;
		}
		ticksSinceSeal = 0;
		ShopAllocation.Holdings holdings = null;
		for (RequestList r : shopping.requests())
		{
			if (!r.open() || !r.ownedBy(self))
			{
				continue;
			}
			if (holdings == null)
			{
				holdings = ShopAllocation.Holdings.from(group.sources);
			}
			Set<Integer> reached = RequestBoard.reached(RequestBoard.card(r, Collections.emptyList(), holdings,
				this::name));
			if (!reached.isEmpty())
			{
				postIfDone(shopping.closeItems(r.id, reached, self, System.currentTimeMillis()));
			}
		}
	}

	// ---- What the panel shows; any thread ----

	String self()
	{
		return group.self;
	}

	List<String> members()
	{
		List<String> roster = new ArrayList<>(group.members);
		if (roster.isEmpty() && !group.self.isEmpty())
		{
			roster.add(group.self);
		}
		return roster;
	}

	boolean syncing()
	{
		return connected && group.syncing;
	}

	ShoppingSync shopping()
	{
		return shopping;
	}

	ShopPresets presets()
	{
		return presets;
	}

	String name(int id)
	{
		String n = names.get(id);
		return n == null ? "Item " + id : n;
	}

	ShoppingBoard.Inputs inputs()
	{
		ShoppingSync shop = shopping;
		return new ShoppingBoard.Inputs(questData, presets, shop::progress,
			ShopAllocation.Holdings.from(group.sources), id -> tradeable.getOrDefault(id, false), this::name,
			new ShopSources.Viewer(ownLevels, shop.progress(group.self)));
	}

	List<RequestBoard.Card> requestCards()
	{
		List<RequestBoard.Card> out = new ArrayList<>();
		ShopAllocation.Holdings holdings = ShopAllocation.Holdings.from(group.sources);
		for (RequestList r : shopping.requests())
		{
			out.add(RequestBoard.card(r, shopping.claims(r.id), holdings, this::name));
		}
		return out;
	}

	// ---- The tab's buttons ----

	boolean addShoppingList(String name, String preset, List<String> picks, List<String> members,
		Map<Integer, Integer> items)
	{
		String self = group.self;
		boolean ok = !self.isEmpty() && !members.isEmpty() && shopping.add(ShoppingList.create(name, preset, picks,
			members, items, self, System.currentTimeMillis()));
		if (ok)
		{
			resolve(shoppingItemIds());
		}
		return ok;
	}

	boolean renameShoppingList(String id, String name)
	{
		String self = group.self;
		return !self.isEmpty() && shopping.rename(id, name, self, System.currentTimeMillis());
	}

	boolean removeShoppingList(String id)
	{
		String self = group.self;
		return !self.isEmpty() && shopping.remove(id, self, System.currentTimeMillis());
	}

	/** A request of this player's own; a blank name becomes "Name's requests". False when refused. */
	boolean addRequest(String name, Map<Integer, Integer> items)
	{
		String self = group.self;
		if (self.isEmpty())
		{
			return false;
		}
		long now = System.currentTimeMillis();
		RequestList r = RequestList.create(name, items, self, now);
		boolean ok = shopping.addRequest(r);
		if (ok)
		{
			resolve(r.items.keySet());
			postRequest(RequestBoard.made(r, this::name, now));
		}
		return ok;
	}

	boolean renameRequest(String id, String name)
	{
		String self = group.self;
		return !self.isEmpty() && shopping.renameRequest(id, name, self, System.currentTimeMillis());
	}

	boolean removeRequest(String id)
	{
		String self = group.self;
		return !self.isEmpty() && shopping.removeRequest(id, self, System.currentTimeMillis());
	}

	/** The owner closes the whole list by hand: no "done" event, since the group may not have it all. */
	boolean closeRequest(String id)
	{
		String self = group.self;
		return !self.isEmpty() && shopping.closeRequest(id, self, System.currentTimeMillis());
	}

	boolean closeRequestItem(String id, int itemId)
	{
		String self = group.self;
		if (self.isEmpty())
		{
			return false;
		}
		RequestList next = shopping.closeItems(id, Collections.singleton(itemId), self, System.currentTimeMillis());
		postIfDone(next);
		return next != null;
	}

	/** "I'll get it" (or taking it back): anyone, on an open item. */
	boolean claimRequest(String id, int itemId, boolean claimed)
	{
		String self = group.self;
		long now = System.currentTimeMillis();
		if (self.isEmpty() || !shopping.claim(id, itemId, self, claimed, now))
		{
			return false;
		}
		RequestList r = shopping.request(id);
		if (claimed && r != null)
		{
			postRequest(RequestBoard.claimed(r, itemId, name(itemId), self, now));
		}
		return true;
	}

	private void postIfDone(RequestList next)
	{
		if (next != null && next.closed)
		{
			postRequest(RequestBoard.done(next, next.at));
		}
	}

	/** One of this player's request events, for GIM to show and share under its own switches. */
	private void postRequest(GroupEvent event)
	{
		Map<String, Object> m = ShoppingBridge.event(event);
		if (m != null)
		{
			bridge.send(ShoppingBridge.EVENT, m);
		}
	}

	// ---- Item names ----

	/** Items whose name or tradeability is still unknown; looked up on the next tick. */
	private final Set<Integer> unresolved = ConcurrentHashMap.newKeySet();

	void resolve(Collection<Integer> ids)
	{
		for (int id : ids)
		{
			if (!tradeable.containsKey(id))
			{
				unresolved.add(id);
			}
		}
	}

	/** Remembers a name the item search found. */
	void named(int id, String name)
	{
		names.putIfAbsent(id, name);
	}

	/** Client thread. */
	void resolveNow(Game game)
	{
		if (unresolved.isEmpty())
		{
			return;
		}
		boolean any = false;
		for (Integer id : new ArrayList<>(unresolved))
		{
			unresolved.remove(id);
			ItemInfo info = game.item(id);
			if (info != null)
			{
				names.put(id, info.name);
				tradeable.put(id, info.tradeable);
				any = true;
			}
		}
		if (any)
		{
			onChange.run();
		}
	}

	/** Every item any live list may show, for names and whether it can change hands. */
	Set<Integer> shoppingItemIds()
	{
		Set<Integer> ids = new HashSet<>();
		for (RequestList r : shopping.requests())
		{
			ids.addAll(r.items.keySet());
		}
		ShopPresets p0 = presets;
		QuestData data = questData;
		for (ShoppingList l : shopping.active())
		{
			ids.addAll(l.items.keySet());
			ShopPresets.Preset p = l.custom() ? null : p0.preset(l.preset);
			if (p == null)
			{
				continue;
			}
			for (QuestData.Quest q : ShopNeeds.closure(data, p.roots(l.picks)))
			{
				q.items().stream().filter(ShopNeeds::shoppable).forEach(i -> ids.add(i.itemId()));
			}
		}
		return ids;
	}
}
