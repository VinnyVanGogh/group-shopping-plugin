package com.vinnyvangogh.groupshopping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.runelite.client.events.PluginMessage;

/**
 * Group Shopping's side of the contract with GIM Utilities (docs/contracts/group-shopping-v1.md in
 * group-ironman-plugin). GIM owns the group and the party: it passes this plugin's party payloads both ways unread
 * and keeps its saved state unread. Everything travels as RuneLite's {@link PluginMessage} on the event bus, in the
 * {@code group-shopping} namespace: no reflection, no shared classes, no dependency either way.
 *
 * <p>The builders and readers are pure and static, so {@code GroupShoppingContractTest} checks each one against the
 * fixtures GIM tests too. Any thread: the bus posts synchronously on the caller's thread.
 */
final class ShoppingBridge
{
	static final String NAMESPACE = "group-shopping";
	static final int VERSION = 1;
	/** What this plugin puts in {@code source}. */
	static final String SOURCE = "group-shopping";
	/** What GIM puts in {@code source}; anything else, our own messages included, is ignored. */
	static final String GIM = "gim-utilities";

	// GIM to Group Shopping.
	static final String HELLO = "hello";
	static final String SNAPSHOT = "snapshot";
	static final String PARTY = "party";
	static final String JOINED = "joined";
	static final String RESTORE = "restore";
	static final String ADD = "add";
	static final String OPEN = "open";
	/** Both ways: the sender is stopping. */
	static final String BYE = "bye";
	// Group Shopping to GIM.
	static final String READY = "ready";
	static final String REQUEST = "request";
	static final String SEND = "send";
	static final String STORE = "store";
	static final String EVENT = "event";

	private final Consumer<Object> bus;

	ShoppingBridge(Consumer<Object> bus)
	{
		this.bus = bus;
	}

	void send(String name, Map<String, Object> data)
	{
		bus.accept(new PluginMessage(NAMESPACE, name, data));
	}

	/** True when {@code m} is a message from GIM to this plugin. */
	static boolean fromGim(PluginMessage m)
	{
		Map<String, Object> data = m.getData();
		return NAMESPACE.equals(m.getNamespace()) && data != null && GIM.equals(data.get("source"));
	}

	private static Map<String, Object> envelope()
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("v", VERSION);
		m.put("source", SOURCE);
		return m;
	}

	static Map<String, Object> ready(String version)
	{
		Map<String, Object> m = envelope();
		m.put("version", version);
		return m;
	}

	/** Ask GIM for a fresh {@code snapshot}. */
	static Map<String, Object> request()
	{
		return envelope();
	}

	static Map<String, Object> bye()
	{
		return envelope();
	}

	/** One party payload for GIM to send to the group. */
	static Map<String, Object> send(String payload)
	{
		Map<String, Object> m = envelope();
		m.put("payload", payload);
		return m;
	}

	/** This plugin's whole saved state, as {@code ShoppingSync.toCache} JSON text, for GIM's cache file. */
	static Map<String, Object> store(String cache)
	{
		Map<String, Object> m = envelope();
		m.put("cache", cache);
		return m;
	}

	/**
	 * One of this player's request events, for GIM to show and share; null when {@code e} is not a request event GIM
	 * would accept (another kind, or no member).
	 */
	static Map<String, Object> event(GroupEvent e)
	{
		if (e == null || e.type != GroupEvent.Type.REQUEST || e.member.isEmpty()
			|| e.number < RequestBoard.KIND_MADE || e.number > RequestBoard.KIND_DONE)
		{
			return null;
		}
		Map<String, Object> m = envelope();
		m.put("type", "REQUEST");
		m.put("member", e.member);
		m.put("kind", (int) e.number);
		m.put("list", e.text);
		m.put("detail", e.detail);
		if (e.number == RequestBoard.KIND_CLAIMED && !e.items.isEmpty())
		{
			m.put("itemId", e.items.keySet().iterator().next());
		}
		return m;
	}

	/** What GIM last said about the group. Immutable. */
	static final class Snapshot
	{
		static final Snapshot EMPTY = new Snapshot("", Collections.emptyList(), false, Collections.emptyList());

		/** This player, empty before login. */
		final String self;
		/** The group's names in its order, this player included. */
		final List<String> members;
		/** Connected to the group's party: edits can reach the group. */
		final boolean syncing;
		/** Everything "Who has it?" searches: each member's banks and carried items, and group storage. */
		final List<GroupSearch.Source> sources;

		Snapshot(String self, List<String> members, boolean syncing, List<GroupSearch.Source> sources)
		{
			this.self = self;
			this.members = Collections.unmodifiableList(new ArrayList<>(members));
			this.syncing = syncing;
			this.sources = Collections.unmodifiableList(new ArrayList<>(sources));
		}
	}

	/** Reads a {@code snapshot}; anything malformed reads as empty rather than throwing. */
	static Snapshot snapshot(Map<String, Object> data)
	{
		String self = string(data.get("self"));
		List<String> members = new ArrayList<>();
		if (data.get("members") instanceof List)
		{
			for (Object o : (List<?>) data.get("members"))
			{
				if (o instanceof String && !((String) o).isEmpty())
				{
					members.add((String) o);
				}
			}
		}
		if (!self.isEmpty() && members.stream().noneMatch(n -> n.equalsIgnoreCase(self)))
		{
			members.add(self);
		}
		List<GroupSearch.Source> sources = new ArrayList<>();
		if (data.get("sources") instanceof List)
		{
			for (Object o : (List<?>) data.get("sources"))
			{
				if (!(o instanceof Map))
				{
					continue;
				}
				Map<?, ?> s = (Map<?, ?>) o;
				String member = string(s.get("member"));
				String where = string(s.get("where"));
				if (!member.isEmpty() && !where.isEmpty())
				{
					sources.add(new GroupSearch.Source(member, where, items(s.get("items")), -1));
				}
			}
		}
		return new Snapshot(self, members, Boolean.TRUE.equals(data.get("syncing")), sources);
	}

	/** {@code {"<id>": qty}}, ids as decimal strings; bad entries are skipped. In id order. */
	static Map<Integer, Integer> items(Object o)
	{
		Map<Integer, Integer> out = new TreeMap<>();
		if (!(o instanceof Map))
		{
			return out;
		}
		for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet())
		{
			try
			{
				int id = Integer.parseInt(String.valueOf(e.getKey()));
				if (id > 0 && e.getValue() instanceof Number && ((Number) e.getValue()).longValue() > 0)
				{
					out.put(id, (int) Math.min(Integer.MAX_VALUE, ((Number) e.getValue()).longValue()));
				}
			}
			catch (NumberFormatException ignored)
			{
				// Not an item id: skip it.
			}
		}
		return out;
	}

	/** One Gear tab "Add to shopping list" / "Ask the group". */
	static final class Add
	{
		final boolean list;
		final int itemId;
		final String itemName;
		final int quantity;

		Add(boolean list, int itemId, String itemName, int quantity)
		{
			this.list = list;
			this.itemId = itemId;
			this.itemName = itemName;
			this.quantity = quantity;
		}
	}

	/** Reads an {@code add}; null when it names no item or an unknown kind. */
	static Add add(Map<String, Object> data)
	{
		String kind = string(data.get("kind"));
		Object id = data.get("itemId");
		if (!(id instanceof Number) || ((Number) id).intValue() <= 0 || !("list".equals(kind) || "request".equals(kind)))
		{
			return null;
		}
		Object q = data.get("quantity");
		int quantity = q instanceof Number ? Math.max(1, ((Number) q).intValue()) : 1;
		String name = string(data.get("itemName"));
		return new Add("list".equals(kind), ((Number) id).intValue(), name.isEmpty() ? "Item" : name, quantity);
	}

	/** The {@code payload} of a {@code party} message, or null. */
	static String payload(Map<String, Object> data)
	{
		Object p = data.get("payload");
		return p instanceof String ? (String) p : null;
	}

	/** The {@code cache} of a {@code restore}, or null when GIM has none. */
	static String cache(Map<String, Object> data)
	{
		Object c = data.get("cache");
		return c instanceof String ? (String) c : null;
	}

	static String string(Object o)
	{
		return o instanceof String ? (String) o : "";
	}
}
