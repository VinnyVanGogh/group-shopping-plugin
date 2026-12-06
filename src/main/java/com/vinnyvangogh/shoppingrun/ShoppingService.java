package com.vinnyvangogh.shoppingrun;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.coords.WorldPoint;

/**
 * Everything Shopping Run does: solo and group lists and their merge rules ({@link ShoppingSync}), requests and
 * claims, quest progress, the shop alert and auto-closing request items the player holds. It keeps its own book
 * ({@link ShoppingStore}), sends group lists over its own RuneLite Party message, and answers the public API
 * ({@link ShoppingApi}). No other plugin is needed for any of it.
 *
 * <p>The game, the party and the outside world are reached through {@link Game} and {@link Out}, so the rules here
 * run in tests without a client.
 */
@Slf4j
final class ShoppingService
{
	/** How often this player's quest progress and levels are re-read (about half a minute). */
	static final int QUEST_INTERVAL_TICKS = 50;
	static final int SHOP_ALERT_INTERVAL_TICKS = 3;
	/** How often the owner's client closes request items the player now holds (about three seconds). */
	static final int SEAL_INTERVAL_TICKS = 5;
	/** The own container that holds the bank; its last-seen counts are kept between sessions. */
	static final String BANK = "Bank";
	/** More distinct items than a bank can hold; a saved snapshot is cut here. */
	static final int MAX_BANK_ITEMS = 5000;
	/** Most item names one "still missing" chat line lists. */
	static final int MAX_MISSING_NAMED = 3;
	static final long MISSING_REPEAT_MS = 5 * 60_000;

	/** What this reads from the game; client thread only. */
	interface Game
	{
		/** Real levels by skill name, Overall left out. */
		Map<String, Integer> levels();

		QuestProgress quests(Set<String> wanted);

		/** An item's name and whether it can change hands; null when unknown. */
		ItemInfo item(int id);
	}

	/** Where this sends things. */
	interface Out
	{
		/** One payload for the party; only called while in one. */
		void party(String payload);

		/** One public API event ({@link ShoppingApi}). */
		void api(String namespace, String name, Map<String, Object> data);

		/** One chat line about a party member's request. */
		void banner(String text);

		/** Something shown changed. */
		void changed();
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
	private final Out out;
	private final ShoppingStore store;
	private final ShopVisits shopVisits = new ShopVisits();
	private final Map<Integer, String> names = new ConcurrentHashMap<>();
	private final Map<Integer, Boolean> tradeable = new ConcurrentHashMap<>();
	/** This player's own containers ("Bank", "Inventory", "Worn"): what "Who has it?" counts. */
	private final Map<String, Map<Integer, Integer>> own = new ConcurrentHashMap<>();
	private final ShoppingSync shopping;
	private volatile QuestData questData = QuestData.empty();
	private volatile ShopPresets presets = new ShopPresets();
	private volatile String self = "";
	/** The party's names, this player included; empty out of a party. */
	private volatile List<String> party = Collections.emptyList();
	private volatile boolean syncing;
	private volatile Map<String, Integer> ownLevels = Collections.emptyMap();
	/** The API caller's {@code ref} and namespace while its request runs; {@code apiNamespace} is null when unsolicited. */
	private String ref = "";
	private String apiNamespace;
	private boolean banners = true;
	/** The bank changed since it was last written. */
	private boolean bankDirty;
	/** The bank was just opened: the next tick says once what it still does not hold. */
	private boolean bankCheck;
	/** The last shortfall said in chat and when; the same one is not repeated for {@link #MISSING_REPEAT_MS}. */
	private List<String> saidMissing = Collections.emptyList();
	private long saidMissingAt;
	/** Wall clock; a test sets its own. */
	java.util.function.LongSupplier clock = System::currentTimeMillis;
	private int ticksSinceQuests = QUEST_INTERVAL_TICKS;
	private int ticksSinceShopAlert;
	private int ticksSinceSeal;

	ShoppingService(Gson gson, Out out, ShoppingStore store)
	{
		this.gson = gson;
		this.out = out;
		this.store = store;
		this.shopping = new ShoppingSync(gson, out::party, () ->
		{
			store.changed();
			out.changed();
		});
		shopping.onList(l -> emit(apiNamespace, ShoppingApi.LIST_CHANGED, ShoppingApi.listChanged(l, ref)));
		shopping.onEvent(this::partyEvent);
	}

	/** Executor thread: the bundled quest and preset data. */
	void load()
	{
		questData = QuestData.load(gson);
		presets = ShopPresets.load(gson);
		out.changed();
	}

	// ---- The book; client thread ----

	/**
	 * Keeps {@code profile}'s book from now on: writes the old one, forgets it, and reads the new one. Null (no
	 * profile known yet) or the profile already open changes nothing.
	 */
	void openProfile(String profile)
	{
		if (profile == null || profile.equals(store.profile()))
		{
			return;
		}
		save();
		// A bank seen before any profile was known belongs to the character who just logged in.
		boolean adopt = store.profile() == null && own.containsKey(BANK);
		shopping.clear();
		saidMissing = Collections.emptyList();
		String saved = store.open(profile);
		if (saved != null)
		{
			merge(saved);
		}
		if (adopt)
		{
			bankDirty = true;
		}
		else
		{
			own.remove(BANK);
			bankCheck = false;
			readBank(store.bank());
		}
		out.changed();
	}

	/** Reads the saved bank snapshot into the own containers; anything unreadable counts as never seen. */
	private void readBank(String json)
	{
		if (json == null)
		{
			return;
		}
		try
		{
			JsonElement e = gson.fromJson(json, JsonElement.class);
			if (e != null && e.isJsonArray())
			{
				own.put(BANK, Collections.unmodifiableMap(ItemCounts.fromJson(e, MAX_BANK_ITEMS)));
			}
		}
		catch (RuntimeException e)
		{
			log.debug("unreadable saved bank", e);
		}
	}

	/** Writes the book, and the bank snapshot, when they changed. */
	void save()
	{
		store.flush(() -> gson.toJson(shopping.toCache()));
		Map<Integer, Integer> bank = own.get(BANK);
		if (bankDirty && bank != null && store.profile() != null)
		{
			bankDirty = false;
			store.saveBank(gson.toJson(ItemCounts.toJson(bank)));
		}
	}

	/** Reads saved lists into the book; newest revision of each wins, so reading twice adds nothing. */
	private boolean merge(String cache)
	{
		try
		{
			shopping.fromCache(gson.fromJson(cache, JsonElement.class), System.currentTimeMillis());
			resolve(shoppingItemIds());
			return true;
		}
		catch (RuntimeException e)
		{
			log.debug("unreadable saved shopping state", e);
			return false;
		}
	}

	/** True while the one-time import of older saved lists has yet to run for the open profile. */
	boolean wantsImport()
	{
		return store.profile() != null && !store.imported();
	}

	/**
	 * The older version's saved lists, read once per profile: merged in (never replacing anything newer), then the
	 * import is marked done so it never runs again. False when it had already run or no profile is open.
	 */
	boolean importLegacy(String cache)
	{
		if (!wantsImport())
		{
			return false;
		}
		if (cache != null && merge(cache))
		{
			store.changed();
			save();
		}
		store.markImported();
		out.changed();
		return true;
	}

	// ---- Who is here; client thread ----

	/**
	 * This player and their RuneLite party, as the plugin reads them each tick. {@code party} holds the members'
	 * names, this player's included or not; out of a party it is empty.
	 */
	void group(String self, boolean inParty, List<String> party)
	{
		String me = self == null ? "" : self;
		List<String> roster = new ArrayList<>();
		if (inParty)
		{
			for (String n : party)
			{
				if (n != null && !n.isEmpty() && roster.stream().noneMatch(r -> GroupMembers.key(r).equals(
					GroupMembers.key(n))))
				{
					roster.add(n);
				}
			}
			if (!me.isEmpty() && roster.stream().noneMatch(r -> GroupMembers.key(r).equals(GroupMembers.key(me))))
			{
				roster.add(0, me);
			}
		}
		boolean changed = !me.equals(this.self) || inParty != syncing || !roster.equals(this.party);
		this.self = me;
		this.syncing = inParty;
		this.party = Collections.unmodifiableList(roster);
		if (changed)
		{
			out.changed();
		}
	}

	/** One of this player's own containers, as the game shows it; {@code items} null forgets it. */
	void holding(String where, Map<Integer, Integer> items)
	{
		if (items == null)
		{
			own.remove(where);
			if (BANK.equals(where))
			{
				bankDirty = false;
				store.saveBank(null);
			}
		}
		else
		{
			own.put(where, Collections.unmodifiableMap(new LinkedHashMap<>(items)));
			bankDirty |= BANK.equals(where);
		}
		out.changed();
	}

	/** The bank interface just opened; client thread. The next tick re-checks what the lists still need. */
	void bankOpened()
	{
		bankCheck = true;
	}

	/** True once this profile's bank has been seen, now or in an earlier session. */
	boolean bankSeen()
	{
		return own.containsKey(BANK);
	}

	/** Chat lines for party members' requests; on by default. */
	void banners(boolean on)
	{
		banners = on;
	}

	// ---- The party; client thread ----

	/** A payload from party member {@code member}. */
	void party(String member, String payload)
	{
		if (member == null || member.isEmpty() || !ShoppingSync.isShopping(payload)
			|| GroupMembers.key(member).equals(GroupMembers.key(self)))
		{
			return;
		}
		if (shopping.receive(member, payload))
		{
			resolve(shoppingItemIds());
		}
	}

	/** Someone joined the party, or this player joined one: everyone gets every group list. */
	void joined()
	{
		shopping.resendAll();
	}

	private void partyEvent(String member, GroupEvent e)
	{
		if (banners)
		{
			out.banner(member + " " + RequestBoard.describe(e) + ".");
		}
		api(e, false);
	}

	// ---- Game tick; client thread ----

	void tick(Game game, WorldPoint at, Consumer<String> tell, boolean shopAlert)
	{
		pollQuests(game);
		if (bankCheck)
		{
			bankCheck = false;
			warnMissing(tell);
		}
		if (shopAlert)
		{
			shopAlert(at, tell);
		}
		sealRequests();
		if (syncing && !self.isEmpty())
		{
			shopping.flush(self);
		}
		resolveNow(game);
		save();
	}

	private void pollQuests(Game game)
	{
		String me = self;
		if (++ticksSinceQuests < QUEST_INTERVAL_TICKS || me.isEmpty())
		{
			return;
		}
		ticksSinceQuests = 0;
		ownLevels = game.levels();
		shopping.ownProgress(me, game.quests(QuestStates.wanted(questData)));
		resolve(shoppingItemIds());
	}

	/**
	 * Once per bank open: what this player's lists still need that the bank, inventory and worn items do not cover.
	 * Silent when nothing is missing, or when the bank has never been seen (the tab says so instead).
	 */
	private void warnMissing(Consumer<String> tell)
	{
		String me = self;
		if (me.isEmpty() || !bankSeen())
		{
			return;
		}
		List<ShoppingList> lists = shopping.active();
		if (lists.isEmpty())
		{
			saidMissing = Collections.emptyList();
			return;
		}
		List<String> missing = new ArrayList<>();
		for (ShoppingBoard.Card card : ShoppingBoard.of(lists, inputs()))
		{
			for (ShoppingBoard.Row row : card.rows)
			{
				for (ShopAllocation.Share s : row.line.shares)
				{
					if (!s.unknown && s.shortBy > 0 && GroupMembers.key(s.member).equals(GroupMembers.key(me))
						&& !missing.contains(row.line.name))
					{
						missing.add(row.line.name);
					}
				}
			}
		}
		long now = clock.getAsLong();
		// Compared whole and order-free, not just the names the line shows.
		boolean same = missing.size() == saidMissing.size() && saidMissing.containsAll(missing);
		if (missing.isEmpty() || same && now - saidMissingAt < MISSING_REPEAT_MS)
		{
			// Nothing missing is a change too: the next shortfall is said at once.
			saidMissing = missing.isEmpty() ? missing : saidMissing;
			return;
		}
		saidMissing = missing;
		saidMissingAt = now;
		int shown = Math.min(missing.size(), MAX_MISSING_NAMED);
		String more = missing.size() > shown ? " and " + (missing.size() - shown) + " more" : "";
		tell.accept("Bank is missing " + String.join(", ", missing.subList(0, shown)) + more + ".");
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
	 * Only the owner's client writes a request, so it is the one that closes items now held in full, and posts
	 * "done" (once) when that closes the list.
	 */
	private void sealRequests()
	{
		String me = self;
		if (me.isEmpty() || ++ticksSinceSeal < SEAL_INTERVAL_TICKS)
		{
			return;
		}
		ticksSinceSeal = 0;
		ShopAllocation.Holdings holdings = null;
		for (RequestList r : shopping.requests())
		{
			if (!r.open() || !r.ownedBy(me))
			{
				continue;
			}
			if (holdings == null)
			{
				holdings = ShopAllocation.Holdings.from(sources());
			}
			Set<Integer> reached = RequestBoard.reached(RequestBoard.card(r, Collections.emptyList(), holdings,
				this::name));
			if (!reached.isEmpty())
			{
				postIfDone(shopping.closeItems(r.id, reached, me, System.currentTimeMillis()));
			}
		}
	}

	// ---- What the panel shows; any thread ----

	String self()
	{
		return self;
	}

	/** Who a group list can be for: the party, or just this player out of one. */
	List<String> members()
	{
		List<String> roster = new ArrayList<>(party);
		if (roster.isEmpty() && !self.isEmpty())
		{
			roster.add(self);
		}
		return roster;
	}

	/** In a RuneLite party: group lists reach the others. */
	boolean syncing()
	{
		return syncing;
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

	/** This player's own containers, as "Who has it?" sources. */
	List<GroupSearch.Source> sources()
	{
		String me = self;
		List<GroupSearch.Source> out = new ArrayList<>();
		if (!me.isEmpty())
		{
			own.forEach((where, items) -> out.add(new GroupSearch.Source(me, where, items, -1)));
		}
		return out;
	}

	ShoppingBoard.Inputs inputs()
	{
		ShoppingSync shop = shopping;
		// No bank seen yet: what is held is unknown, not zero, so nothing is judged missing.
		List<GroupSearch.Source> held = bankSeen() ? sources() : Collections.<GroupSearch.Source>emptyList();
		return new ShoppingBoard.Inputs(questData, presets, shop::progress,
			ShopAllocation.Holdings.from(held), id -> tradeable.getOrDefault(id, false), this::name,
			new ShopSources.Viewer(ownLevels, shop.progress(self)));
	}

	List<RequestBoard.Card> requestCards()
	{
		List<RequestBoard.Card> cards = new ArrayList<>();
		ShopAllocation.Holdings holdings = ShopAllocation.Holdings.from(sources());
		for (RequestList r : shopping.requests())
		{
			cards.add(RequestBoard.card(r, shopping.claims(r.id), holdings, this::name));
		}
		return cards;
	}

	// ---- The tab's buttons ----

	/** A group list for {@code members}, or with {@code solo} this player's own list kept on this client. */
	boolean addShoppingList(String name, String preset, List<String> picks, List<String> members,
		Map<Integer, Integer> items, boolean solo)
	{
		String me = self;
		if (me.isEmpty() || !solo && members.isEmpty())
		{
			return false;
		}
		long now = System.currentTimeMillis();
		ShoppingList l = solo ? ShoppingList.createSolo(name, preset, picks, items, me, now)
			: ShoppingList.create(name, preset, picks, members, items, me, now);
		boolean ok = shopping.add(l);
		if (ok)
		{
			resolve(shoppingItemIds());
		}
		return ok;
	}

	/** Makes a solo list a group list for everyone in the party (just this player out of one). */
	boolean shareShoppingList(String id)
	{
		String me = self;
		return !me.isEmpty() && shopping.share(id, me, members(), System.currentTimeMillis());
	}

	boolean renameShoppingList(String id, String name)
	{
		String me = self;
		return !me.isEmpty() && shopping.rename(id, name, me, System.currentTimeMillis());
	}

	boolean removeShoppingList(String id)
	{
		String me = self;
		return !me.isEmpty() && shopping.remove(id, me, System.currentTimeMillis());
	}

	/** A request of this player's own; a blank name becomes "Name's requests". False when refused. */
	boolean addRequest(String name, Map<Integer, Integer> items)
	{
		String me = self;
		if (me.isEmpty())
		{
			return false;
		}
		long now = System.currentTimeMillis();
		RequestList r = RequestList.create(name, items, me, now);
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
		String me = self;
		return !me.isEmpty() && shopping.renameRequest(id, name, me, System.currentTimeMillis());
	}

	boolean removeRequest(String id)
	{
		String me = self;
		return !me.isEmpty() && shopping.removeRequest(id, me, System.currentTimeMillis());
	}

	/** The owner closes the whole list by hand: no "done" event, since the group may not have it all. */
	boolean closeRequest(String id)
	{
		String me = self;
		return !me.isEmpty() && shopping.closeRequest(id, me, System.currentTimeMillis());
	}

	boolean closeRequestItem(String id, int itemId)
	{
		String me = self;
		if (me.isEmpty())
		{
			return false;
		}
		RequestList next = shopping.closeItems(id, Collections.singleton(itemId), me, System.currentTimeMillis());
		postIfDone(next);
		return next != null;
	}

	/** "I'll get it" (or taking it back): anyone, on an open item. */
	boolean claimRequest(String id, int itemId, boolean claimed)
	{
		String me = self;
		long now = System.currentTimeMillis();
		if (me.isEmpty() || !shopping.claim(id, itemId, me, claimed, now))
		{
			return false;
		}
		RequestList r = shopping.request(id);
		if (claimed && r != null)
		{
			postRequest(RequestBoard.claimed(r, itemId, name(itemId), me, now));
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

	/** One of this player's request events: to the party for its banners (while in one), and to API callers. */
	private void postRequest(GroupEvent event)
	{
		if (syncing && !self.isEmpty())
		{
			out.party(ShoppingCodec.encode(gson, event));
		}
		api(event, true);
	}

	private void api(GroupEvent e, boolean mine)
	{
		String name = ShoppingApi.requestEventName(e);
		Map<String, Object> m = ShoppingApi.requestEvent(e, mine, mine ? ref : "");
		if (name != null && m != null)
		{
			emit(mine ? apiNamespace : null, name, m);
		}
	}

	/**
	 * Posts an event on {@code namespace} when replying to a caller's request, or on both the current and legacy
	 * namespaces when unsolicited so subscribers on either namespace see it.
	 */
	private void emit(String namespace, String name, Map<String, Object> data)
	{
		if (namespace != null)
		{
			out.api(namespace, name, ShoppingApi.forNamespace(namespace, data));
			return;
		}
		out.api(ShoppingApi.NAMESPACE, name, ShoppingApi.forNamespace(ShoppingApi.NAMESPACE, data));
		out.api(ShoppingApi.LEGACY_NAMESPACE, name, ShoppingApi.forNamespace(ShoppingApi.LEGACY_NAMESPACE, data));
	}

	// ---- The public API; client thread ----

	/**
	 * One caller's request ({@link ShoppingApi}): {@code createList}, {@code addItems} or {@code request}. Its
	 * effect is posted as the usual event, carrying the caller's {@code ref}; a refusal posts {@code refused}.
	 */
	void api(String name, Map<String, Object> data)
	{
		api(ShoppingApi.NAMESPACE, name, data);
	}

	/** Same as {@link #api(String, Map)}, replying on the namespace the caller used. */
	void api(String namespace, String name, Map<String, Object> data)
	{
		String ns = ShoppingApi.replyNamespace(namespace);
		String r = ShoppingApi.ref(data);
		apiNamespace = ns;
		ref = r;
		try
		{
			String why = run(name, data);
			if (why != null)
			{
				out.api(ns, ShoppingApi.REFUSED, ShoppingApi.forNamespace(ns, ShoppingApi.refused(name, why, r)));
			}
		}
		finally
		{
			apiNamespace = null;
			ref = "";
		}
	}

	/** Null when done, else why not. */
	private String run(String name, Map<String, Object> data)
	{
		if (self.isEmpty())
		{
			return ShoppingApi.LOGGED_OUT;
		}
		Map<Integer, Integer> items = ShoppingApi.items(data.get("items"));
		boolean solo = ShoppingApi.solo(data);
		String listName = ShoppingList.cap(ShoppingApi.string(data.get("name")), ShoppingList.MAX_NAME);
		switch (name)
		{
			case ShoppingApi.CREATE_LIST:
				return createList(data, listName, items, solo);
			case ShoppingApi.ADD_ITEMS:
				return addItems(ShoppingApi.string(data.get("listId")), listName, items, solo);
			case ShoppingApi.REQUEST:
				if (items.isEmpty())
				{
					return ShoppingApi.NO_ITEMS;
				}
				return addRequest(listName, items) ? null : ShoppingApi.FULL;
			default:
				return ShoppingApi.BAD_REQUEST;
		}
	}

	private String createList(Map<String, Object> data, String listName, Map<Integer, Integer> items, boolean solo)
	{
		String preset = ShoppingApi.string(data.get("preset"));
		ShopPresets.Preset p = preset.isEmpty() ? null : presets.preset(preset);
		if (!preset.isEmpty() && p == null)
		{
			return ShoppingApi.BAD_REQUEST;
		}
		if (p == null && (listName.isEmpty() || items.isEmpty()))
		{
			return listName.isEmpty() ? ShoppingApi.BAD_REQUEST : ShoppingApi.NO_ITEMS;
		}
		List<String> members = ShoppingApi.members(data.get("members"));
		if (members.isEmpty())
		{
			members = members();
		}
		boolean ok = p == null ? addShoppingList(listName, "", Collections.emptyList(), members, items, solo)
			: addShoppingList(p.name(), p.id(), ShoppingApi.members(data.get("picks")), members,
				Collections.emptyMap(), solo);
		return ok ? null : ShoppingApi.FULL;
	}

	/** Into {@code listId}, else the live custom list of that name and kind, else a new one by that name. */
	private String addItems(String listId, String listName, Map<Integer, Integer> items, boolean solo)
	{
		if (items.isEmpty())
		{
			return ShoppingApi.NO_ITEMS;
		}
		String me = self;
		long now = System.currentTimeMillis();
		if (!listId.isEmpty())
		{
			ShoppingList l = shopping.list(listId);
			if (l == null || l.removed || !l.custom())
			{
				return ShoppingApi.NO_LIST;
			}
			shopping.addItems(listId, items, me, now);
			resolve(items.keySet());
			return null;
		}
		if (listName.isEmpty())
		{
			return ShoppingApi.BAD_REQUEST;
		}
		ShoppingList named = shopping.findCustom(listName, solo);
		if (named != null)
		{
			shopping.addItems(named.id, items, me, now);
			resolve(items.keySet());
			return null;
		}
		return addShoppingList(listName, "", Collections.emptyList(), members(), items, solo) ? null
			: ShoppingApi.FULL;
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
			out.changed();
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
