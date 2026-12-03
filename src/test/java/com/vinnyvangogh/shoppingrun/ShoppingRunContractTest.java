package com.vinnyvangogh.groupshopping;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.runelite.client.events.PluginMessage;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The public API, v2 (docs/contracts/group-shopping-v2.md): every event this plugin posts matches its fixture in
 * src/test/resources/contracts/group-shopping-v2, every request fixture reads as the contract says, and the
 * one-time import reads the older version's saved lists.
 */
public class GroupShoppingContractTest
{
	private static final Gson GSON = new GsonBuilder().serializeNulls().create();
	private static final long TS = 1764000000000L;

	static JsonObject fixture(String name)
	{
		String path = "/contracts/group-shopping-v2/" + name + ".json";
		try (InputStream in = GroupShoppingContractTest.class.getResourceAsStream(path))
		{
			assertNotNull("missing fixture " + path, in);
			try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return new JsonParser().parse(r).getAsJsonObject();
			}
		}
		catch (java.io.IOException e)
		{
			throw new AssertionError(e);
		}
	}

	static void matches(String fixture, String name, Map<String, Object> data)
	{
		JsonObject want = fixture(fixture);
		assertEquals(want.get("namespace").getAsString(), ShoppingApi.NAMESPACE);
		assertEquals(want.get("name").getAsString(), name);
		JsonElement got = GSON.toJsonTree(data);
		assertEquals("fixture " + fixture + " differs; we send:\n" + GSON.toJson(got), want.get("data"), got);
	}

	/** A caller's message as it arrives on the bus, numbers as Gson reads them (doubles). */
	static PluginMessage incoming(String fixture)
	{
		JsonObject f = fixture(fixture);
		Map<String, Object> data = GSON.fromJson(f.get("data"), new TypeToken<Map<String, Object>>()
		{
		}.getType());
		return new PluginMessage(f.get("namespace").getAsString(), f.get("name").getAsString(), data);
	}

	// ---- What we post ----

	@Test
	public void lifecycleEventsMatchTheirFixtures()
	{
		matches("started", ShoppingApi.STARTED, ShoppingApi.started("2.0.0"));
		matches("stopping", ShoppingApi.STOPPING, ShoppingApi.stopping());
		matches("refused", ShoppingApi.REFUSED, ShoppingApi.refused(ShoppingApi.CREATE_LIST, ShoppingApi.LOGGED_OUT,
			"qr-1"));
	}

	@Test
	public void listChangedMatchesItsFixture()
	{
		Map<Integer, Integer> items = new LinkedHashMap<>();
		items.put(1791, 1);
		items.put(1540, 1);
		ShoppingList l = new ShoppingList("abc123", "Dragon Slayer I", "", Collections.emptyList(),
			Collections.singletonList("Ember"), items, 1, TS, "Ember", ShoppingList.ADDED, false, TS, "Ember", true);
		matches("list-changed", ShoppingApi.LIST_CHANGED, ShoppingApi.listChanged(l, "qr-1"));
	}

	@Test
	public void requestEventsMatchTheirFixtures()
	{
		RequestList r = new RequestList("req1", "Ember", "Fire cape", Collections.singletonMap(385, 50),
			Collections.emptyList(), false, false, 1, TS, TS, "added");
		GroupEvent made = RequestBoard.made(r, id -> "Shark", TS);
		assertEquals(ShoppingApi.REQUEST_MADE, ShoppingApi.requestEventName(made));
		matches("request-made", ShoppingApi.REQUEST_MADE, ShoppingApi.requestEvent(made, true, "ask-1"));
		GroupEvent claimed = RequestBoard.claimed(r, 385, "Shark", "Moss", TS);
		assertEquals(ShoppingApi.REQUEST_CLAIMED, ShoppingApi.requestEventName(claimed));
		matches("request-claimed", ShoppingApi.REQUEST_CLAIMED, ShoppingApi.requestEvent(claimed, false, ""));
		GroupEvent done = RequestBoard.done(r, TS);
		assertEquals(ShoppingApi.REQUEST_DONE, ShoppingApi.requestEventName(done));
		matches("request-done", ShoppingApi.REQUEST_DONE, ShoppingApi.requestEvent(done, true, null));
	}

	@Test
	public void theImportsTwoMessagesMatchTheirFixtures()
	{
		matches("legacy-ready", ShoppingApi.LEGACY_READY, ShoppingApi.legacyReady("2.0.0"));
		matches("legacy-bye", ShoppingApi.LEGACY_BYE, ShoppingApi.legacyBye());
	}

	// ---- What we read ----

	@Test
	public void everyRequestFixtureIsARequest()
	{
		for (String f : Arrays.asList("hello", "open", "create-list-solo", "create-list-group", "add-items",
			"request"))
		{
			assertEquals(f, ShoppingApi.Kind.REQUEST, ShoppingApi.kind(incoming(f)));
		}
		assertEquals(ShoppingApi.Kind.LEGACY, ShoppingApi.kind(incoming("legacy-hello")));
		assertEquals(ShoppingApi.Kind.LEGACY, ShoppingApi.kind(incoming("legacy-restore")));
	}

	@Test
	public void ourOwnEventsAndOtherNamespacesAreIgnored()
	{
		assertEquals(ShoppingApi.Kind.IGNORE, ShoppingApi.kind(ShoppingApi.message(ShoppingApi.STARTED,
			ShoppingApi.started("2"))));
		// Even a request name, when we sent it, is never read back as a request.
		assertEquals(ShoppingApi.Kind.IGNORE, ShoppingApi.kind(ShoppingApi.message(ShoppingApi.CREATE_LIST,
			ShoppingApi.stopping())));
		assertEquals(ShoppingApi.Kind.IGNORE, ShoppingApi.kind(new PluginMessage("shortestpath", "path",
			Collections.singletonMap("source", "x"))));
		// The older version's other messages (party traffic, snapshots) are not read at all.
		Map<String, Object> snapshot = new LinkedHashMap<>();
		snapshot.put("v", 1);
		snapshot.put("source", ShoppingApi.LEGACY_SOURCE);
		assertEquals(ShoppingApi.Kind.IGNORE, ShoppingApi.kind(new PluginMessage(ShoppingApi.NAMESPACE, "snapshot",
			snapshot)));
		assertEquals(ShoppingApi.Kind.IGNORE, ShoppingApi.kind(new PluginMessage(ShoppingApi.NAMESPACE, "add",
			snapshot)));
	}

	@Test
	public void itemsReadAsAMapOrAList()
	{
		Map<Integer, Integer> solo = ShoppingApi.items(incoming("create-list-solo").getData().get("items"));
		assertEquals(3, solo.size());
		assertEquals(Integer.valueOf(1), solo.get(1540));
		Map<Integer, Integer> group = ShoppingApi.items(incoming("create-list-group").getData().get("items"));
		assertEquals(Integer.valueOf(20), group.get(385));
		assertEquals(Integer.valueOf(8), group.get(3024));
		// Junk is skipped rather than thrown on.
		assertTrue(ShoppingApi.items("nope").isEmpty());
		assertTrue(ShoppingApi.items(Collections.singletonMap("x", 3)).isEmpty());
		assertTrue(ShoppingApi.items(Collections.singletonMap("5", -1)).isEmpty());
	}

	@Test
	public void aListIsSoloUnlessTheCallerSaysOtherwise()
	{
		assertTrue(ShoppingApi.solo(Collections.emptyMap()));
		assertTrue(ShoppingApi.solo(incoming("create-list-solo").getData()));
		assertFalse(ShoppingApi.solo(incoming("create-list-group").getData()));
	}

	@Test
	public void theRestoreCacheIsReadAndAnEmptyOneIsNone()
	{
		assertNotNull(ShoppingApi.legacyRestore(incoming("legacy-restore").getData()));
		assertNull(ShoppingApi.legacyRestore(incoming("legacy-restore-empty").getData()));
	}

	@Test
	public void olderSettingsAreCopiedOnceAndOursWin()
	{
		Map<String, String> old = new java.util.HashMap<>();
		old.put(GroupShoppingConfig.KEY_SHOP_ALERT, "true");
		old.put(GroupShoppingConfig.KEY_PATH_STOP, "true");
		Map<String, String> ours = new java.util.HashMap<>();
		ours.put(GroupShoppingConfig.KEY_PATH_STOP, "false");
		int n = ConfigMigration.copy(ConfigMigration.KEYS, old::get, ours::get, ours::put);
		assertEquals(1, n);
		assertEquals("true", ours.get(GroupShoppingConfig.KEY_SHOP_ALERT));
		assertEquals("false", ours.get(GroupShoppingConfig.KEY_PATH_STOP));
		assertEquals(0, ConfigMigration.copy(ConfigMigration.KEYS, old::get, ours::get, ours::put));
	}
}
