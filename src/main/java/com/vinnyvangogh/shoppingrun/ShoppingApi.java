package com.vinnyvangogh.shoppingrun;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.runelite.client.events.PluginMessage;

/**
 * Shopping Run's public API (docs/contracts/shopping-run-v2.md): RuneLite {@link PluginMessage}s in the
 * {@code shopping-run} namespace that any plugin may send to open the panel, make a list, add items to one or ask
 * the group for items, and the events this plugin posts back when lists and requests change. Shopping Run owns
 * the lists; callers never see its classes, and nothing here uses reflection.
 *
 * <p>For one version this plugin also accepts the previous {@code group-shopping} namespace and replies on the
 * namespace the caller used, with loop protection on both sources.
 *
 * <p>Version 1 of the namespace was a bridge to another plugin that kept the lists. Only the part a one-time import
 * of those saved lists needs is still read ({@link #legacyReady}, {@link #legacyRestore}).
 *
 * <p>The builders and readers are pure and static, so {@code ShoppingRunContractTest} checks each one against the
 * contract's fixtures. Any thread: the bus posts synchronously on the caller's thread.
 */
final class ShoppingApi
{
	static final String NAMESPACE = "shopping-run";
	/** Accepted for one version so callers on the old namespace can switch in any order. */
	static final String LEGACY_NAMESPACE = "group-shopping";
	static final int VERSION = 2;
	/** What this plugin puts in {@code source}; messages carrying either source are never read as requests. */
	static final String SOURCE = "shopping-run";
	static final String LEGACY_SOURCE_SELF = "group-shopping";

	// Requests in.
	static final String HELLO = "hello";
	static final String OPEN = "open";
	static final String CREATE_LIST = "createList";
	static final String ADD_ITEMS = "addItems";
	static final String REQUEST = "request";

	// Events out.
	static final String STARTED = "started";
	static final String STOPPING = "stopping";
	static final String LIST_CHANGED = "listChanged";
	static final String REQUEST_MADE = "requestMade";
	static final String REQUEST_CLAIMED = "requestClaimed";
	static final String REQUEST_DONE = "requestDone";
	static final String REFUSED = "refused";

	// Why a request was refused.
	static final String LOGGED_OUT = "logged-out";
	static final String NO_ITEMS = "no-items";
	static final String NO_LIST = "no-list";
	static final String FULL = "full";
	static final String BAD_REQUEST = "bad-request";

	/** Longest {@code ref} echoed back; a caller's correlation id, never shown. */
	static final int MAX_REF = 64;

	// The older namespace version, read only for the one-time import.
	static final int LEGACY_VERSION = 1;
	static final String LEGACY_SOURCE = "gim-utilities";
	static final String LEGACY_HELLO = "hello";
	static final String LEGACY_READY = "ready";
	static final String LEGACY_RESTORE = "restore";
	static final String LEGACY_BYE = "bye";

	private ShoppingApi()
	{
	}

	/** What one incoming message is. */
	enum Kind
	{
		/** Not for this plugin: another namespace, one of its own events, or something unknown. */
		IGNORE,
		/** A request from a caller. */
		REQUEST,
		/** The older version's saved lists or hello, for the one-time import. */
		LEGACY
	}

	static boolean isOurNamespace(String namespace)
	{
		return NAMESPACE.equals(namespace) || LEGACY_NAMESPACE.equals(namespace);
	}

	static boolean isOurSource(Object source)
	{
		return SOURCE.equals(source) || LEGACY_SOURCE_SELF.equals(source);
	}

	/** Replies go back on the namespace the caller used (defaulting to {@link #NAMESPACE}). */
	static String replyNamespace(String incomingNamespace)
	{
		return LEGACY_NAMESPACE.equals(incomingNamespace) ? LEGACY_NAMESPACE : NAMESPACE;
	}

	/** Adjusts {@code source} to match {@code namespace} when replying on the legacy alias. */
	static Map<String, Object> forNamespace(String namespace, Map<String, Object> data)
	{
		if (data == null)
		{
			return Collections.emptyMap();
		}
		if (LEGACY_NAMESPACE.equals(replyNamespace(namespace)) && SOURCE.equals(data.get("source")))
		{
			Map<String, Object> copy = new LinkedHashMap<>(data);
			copy.put("source", LEGACY_SOURCE_SELF);
			return copy;
		}
		return data;
	}

	static Kind kind(PluginMessage m)
	{
		Map<String, Object> data = m.getData();
		if (!isOurNamespace(m.getNamespace()) || data == null || isOurSource(data.get("source")))
		{
			return Kind.IGNORE;
		}
		if (LEGACY_SOURCE.equals(data.get("source")) && version(data) <= LEGACY_VERSION)
		{
			return LEGACY_RESTORE.equals(m.getName()) || LEGACY_HELLO.equals(m.getName()) ? Kind.LEGACY
				: Kind.IGNORE;
		}
		switch (m.getName())
		{
			case HELLO:
			case OPEN:
			case CREATE_LIST:
			case ADD_ITEMS:
			case REQUEST:
				return Kind.REQUEST;
			default:
				return Kind.IGNORE;
		}
	}

	private static int version(Map<String, Object> data)
	{
		Object v = data.get("v");
		return v instanceof Number ? ((Number) v).intValue() : 0;
	}

	private static Map<String, Object> envelope()
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("v", VERSION);
		m.put("source", SOURCE);
		return m;
	}

	private static Map<String, Object> withRef(Map<String, Object> m, String ref)
	{
		if (ref != null && !ref.isEmpty())
		{
			m.put("ref", ref);
		}
		return m;
	}

	// ---- Reading requests ----

	/** A caller's correlation id, echoed on the answer; empty when none. */
	static String ref(Map<String, Object> data)
	{
		return ShoppingList.cap(string(data.get("ref")), MAX_REF);
	}

	/** {@code solo}: true unless the caller says false, so nothing reaches the group by accident. */
	static boolean solo(Map<String, Object> data)
	{
		return !Boolean.FALSE.equals(data.get("solo"));
	}

	/**
	 * {@code items}: either {@code {"<id>": qty}} or {@code [{"id": id, "qty": qty}, ...]}; bad entries are skipped,
	 * quantities of one id are summed. In id order.
	 */
	static Map<Integer, Integer> items(Object o)
	{
		Map<Integer, Integer> out = new TreeMap<>();
		if (o instanceof Map)
		{
			for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet())
			{
				put(out, parseId(e.getKey()), e.getValue());
			}
		}
		else if (o instanceof List)
		{
			for (Object one : (List<?>) o)
			{
				if (one instanceof Map)
				{
					Map<?, ?> m = (Map<?, ?>) one;
					put(out, parseId(m.get("id")), m.containsKey("qty") ? m.get("qty") : m.get("quantity"));
				}
			}
		}
		return ShoppingList.capItems(out);
	}

	private static void put(Map<Integer, Integer> out, int id, Object qty)
	{
		if (id <= 0 || !(qty instanceof Number) || ((Number) qty).longValue() <= 0)
		{
			return;
		}
		long q = Math.min(ShoppingList.MAX_QUANTITY, ((Number) qty).longValue());
		out.merge(id, (int) q, (a, b) -> (int) Math.min(ShoppingList.MAX_QUANTITY, (long) a + b));
	}

	private static int parseId(Object key)
	{
		if (key instanceof Number)
		{
			return ((Number) key).intValue();
		}
		try
		{
			return key == null ? 0 : Integer.parseInt(String.valueOf(key).trim());
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}

	/** {@code members}: names, empty when none were given. */
	static List<String> members(Object o)
	{
		List<String> out = new ArrayList<>();
		if (o instanceof List)
		{
			for (Object n : (List<?>) o)
			{
				String s = ShoppingList.cap(string(n), ShoppingList.MAX_TEXT);
				if (!s.isEmpty() && out.size() < ShoppingList.MAX_MEMBERS)
				{
					out.add(s);
				}
			}
		}
		return out;
	}

	static String string(Object o)
	{
		return o instanceof String ? (String) o : "";
	}

	// ---- Events out ----

	static Map<String, Object> started(String version)
	{
		Map<String, Object> m = envelope();
		m.put("version", version);
		return m;
	}

	static Map<String, Object> stopping()
	{
		return envelope();
	}

	/** One list revision this plugin took, own or the party's. */
	static Map<String, Object> listChanged(ShoppingList l, String ref)
	{
		Map<String, Object> m = envelope();
		m.put("listId", l.id);
		m.put("name", l.name);
		m.put("solo", l.solo);
		m.put("removed", l.removed);
		m.put("action", l.action);
		m.put("by", l.by);
		m.put("rev", l.rev);
		m.put("preset", l.preset);
		m.put("members", new ArrayList<>(l.members));
		m.put("items", itemsOut(l.items));
		return withRef(m, ref);
	}

	/**
	 * A request event, this player's own ({@code own}) or a party member's: made, claimed or done. Null when it is
	 * not one of those kinds.
	 */
	static Map<String, Object> requestEvent(GroupEvent e, boolean own, String ref)
	{
		if (e == null || e.member.isEmpty() || e.number < RequestBoard.KIND_MADE || e.number > RequestBoard.KIND_DONE)
		{
			return null;
		}
		Map<String, Object> m = envelope();
		m.put("requestId", e.id);
		m.put("name", e.text);
		m.put("member", e.member);
		m.put("detail", e.detail);
		m.put("own", own);
		if (e.number == RequestBoard.KIND_CLAIMED && !e.items.isEmpty())
		{
			m.put("itemId", e.items.keySet().iterator().next());
		}
		return withRef(m, ref);
	}

	/** The event name for a request event's kind; null for none. */
	static String requestEventName(GroupEvent e)
	{
		if (e == null)
		{
			return null;
		}
		if (e.number == RequestBoard.KIND_MADE)
		{
			return REQUEST_MADE;
		}
		if (e.number == RequestBoard.KIND_CLAIMED)
		{
			return REQUEST_CLAIMED;
		}
		return e.number == RequestBoard.KIND_DONE ? REQUEST_DONE : null;
	}

	static Map<String, Object> refused(String request, String reason, String ref)
	{
		Map<String, Object> m = envelope();
		m.put("request", request);
		m.put("reason", reason);
		return withRef(m, ref);
	}

	/** {@code {"<id>": qty}}, ids as decimal strings, in id order. */
	static Map<String, Object> itemsOut(Map<Integer, Integer> items)
	{
		Map<String, Object> out = new LinkedHashMap<>();
		new TreeMap<>(items).forEach((id, qty) -> out.put(String.valueOf(id), qty));
		return out;
	}

	// ---- The one-time import ----

	/** Asks the older version's owner for its saved lists; it answers with {@code restore}. */
	static Map<String, Object> legacyReady(String version)
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("v", LEGACY_VERSION);
		m.put("source", LEGACY_SOURCE_SELF);
		m.put("version", version);
		return m;
	}

	/** Says the import is over, so the older owner stops treating this plugin as its partner. */
	static Map<String, Object> legacyBye()
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("v", LEGACY_VERSION);
		m.put("source", LEGACY_SOURCE_SELF);
		return m;
	}

	/** The saved lists in a {@code restore}, as {@link ShoppingSync#toCache} JSON text; null when it holds none. */
	static String legacyRestore(Map<String, Object> data)
	{
		Object c = data == null ? null : data.get("cache");
		return c instanceof String && !((String) c).isEmpty() ? (String) c : null;
	}

	static PluginMessage message(String name, Map<String, Object> data)
	{
		return message(NAMESPACE, name, data);
	}

	static PluginMessage message(String namespace, String name, Map<String, Object> data)
	{
		String ns = replyNamespace(namespace);
		return new PluginMessage(ns, name, forNamespace(ns, data));
	}
}
