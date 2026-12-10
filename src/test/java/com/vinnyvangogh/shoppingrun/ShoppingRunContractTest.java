package com.vinnyvangogh.shoppingrun;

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
 * The public API, v2 (docs/contracts/shopping-run-v2.md): every event this plugin posts matches its fixture in
 * src/test/resources/contracts/shopping-run-v2, every request fixture reads as the contract says, and the
 * one-time import reads the older version's saved lists.
 */
public class ShoppingRunContractTest
{
	private static final Gson GSON = new GsonBuilder().serializeNulls().create();
	private static final long TS = 1764000000000L;

	static JsonObject fixture(String name)
	{
		String path = "/contracts/shopping-run-v2/" + name + ".json";
		try (InputStream in = ShoppingRunContractTest.class.getResourceAsStream(path))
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
		matches(fixture, ShoppingApi.NAMESPACE, name, data);
	}

	static void matches(String fixture, String namespace, String name, Map<String, Object> data)
	{
		JsonObject want = fixture(fixture);
		assertEquals(want.get("namespace").getAsString(), namespace);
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
		matches("legacy-ready", ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.LEGACY_READY,
			ShoppingApi.legacyReady("2.0.0"));
		matches("legacy-bye", ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.LEGACY_BYE, ShoppingApi.legacyBye());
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
		old.put(ShoppingRunConfig.KEY_SHOP_ALERT, "true");
		old.put(ShoppingRunConfig.KEY_PATH_STOP, "true");
		Map<String, String> ours = new java.util.HashMap<>();
		ours.put(ShoppingRunConfig.KEY_PATH_STOP, "false");
		int n = ConfigMigration.copy(ConfigMigration.KEYS, old::get, ours::get, ours::put);
		assertEquals(1, n);
		assertEquals("true", ours.get(ShoppingRunConfig.KEY_SHOP_ALERT));
		assertEquals("false", ours.get(ShoppingRunConfig.KEY_PATH_STOP));
		assertEquals(0, ConfigMigration.copy(ConfigMigration.KEYS, old::get, ours::get, ours::put));
	}

	@Test
	public void aliasNamespaceIsAcceptedAndRepliesOnTheCallersNamespace()
	{
		assertEquals("shopping-run", ShoppingApi.NAMESPACE);
		assertEquals("group-shopping", ShoppingApi.LEGACY_NAMESPACE);
		for (String f : Arrays.asList("hello", "open", "create-list-solo", "create-list-group", "add-items",
			"request"))
		{
			PluginMessage newNs = incoming(f);
			PluginMessage oldNs = new PluginMessage(ShoppingApi.LEGACY_NAMESPACE, newNs.getName(), newNs.getData());
			assertEquals(f + " on old namespace", ShoppingApi.Kind.REQUEST, ShoppingApi.kind(oldNs));
		}
		PluginMessage oldReply = ShoppingApi.message(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.STARTED,
			ShoppingApi.started("2.0.0"));
		assertEquals(ShoppingApi.LEGACY_NAMESPACE, oldReply.getNamespace());
		assertEquals(ShoppingApi.LEGACY_SOURCE_SELF, oldReply.getData().get("source"));

		PluginMessage newReply = ShoppingApi.message(ShoppingApi.NAMESPACE, ShoppingApi.STARTED,
			ShoppingApi.started("2.0.0"));
		assertEquals(ShoppingApi.NAMESPACE, newReply.getNamespace());
		assertEquals(ShoppingApi.SOURCE, newReply.getData().get("source"));
	}

	@Test
	public void sourceLoopProtectionHoldsForBothNamespaces()
	{
		for (String ns : Arrays.asList(ShoppingApi.NAMESPACE, ShoppingApi.LEGACY_NAMESPACE))
		{
			for (String src : Arrays.asList(ShoppingApi.SOURCE, ShoppingApi.LEGACY_SOURCE_SELF))
			{
				Map<String, Object> data = new LinkedHashMap<>();
				data.put("v", 2);
				data.put("source", src);
				assertEquals(ns + "/" + src + " hello", ShoppingApi.Kind.IGNORE,
					ShoppingApi.kind(new PluginMessage(ns, ShoppingApi.HELLO, data)));
				assertEquals(ns + "/" + src + " createList", ShoppingApi.Kind.IGNORE,
					ShoppingApi.kind(new PluginMessage(ns, ShoppingApi.CREATE_LIST, data)));
			}
		}
	}

	private static final class MemoryStore implements ConfigMigration.Store
	{
		final Map<String, Map<String, String>> global = new LinkedHashMap<>();
		final Map<String, Map<String, Map<String, String>>> profiles = new LinkedHashMap<>();

		@Override
		public java.util.List<String> globalKeys(String group)
		{
			return new java.util.ArrayList<>(global.getOrDefault(group, Collections.emptyMap()).keySet());
		}

		@Override
		public String getGlobal(String group, String key)
		{
			return global.getOrDefault(group, Collections.emptyMap()).get(key);
		}

		@Override
		public void setGlobal(String group, String key, String value)
		{
			global.computeIfAbsent(group, g -> new LinkedHashMap<>()).put(key, value);
		}

		@Override
		public java.util.List<String> profiles()
		{
			java.util.Set<String> all = new java.util.LinkedHashSet<>();
			for (Map<String, Map<String, String>> byProfile : profiles.values())
			{
				all.addAll(byProfile.keySet());
			}
			return new java.util.ArrayList<>(all);
		}

		@Override
		public java.util.List<String> profileKeys(String group, String profile)
		{
			return new java.util.ArrayList<>(profiles.getOrDefault(group, Collections.emptyMap())
				.getOrDefault(profile, Collections.emptyMap()).keySet());
		}

		@Override
		public String getProfile(String group, String profile, String key)
		{
			return profiles.getOrDefault(group, Collections.emptyMap())
				.getOrDefault(profile, Collections.emptyMap()).get(key);
		}

		@Override
		public void setProfile(String group, String profile, String key, String value)
		{
			profiles.computeIfAbsent(group, g -> new LinkedHashMap<>())
				.computeIfAbsent(profile, p -> new LinkedHashMap<>())
				.put(key, value);
		}
	}

	@Test
	public void configMigrationCopiesAllKeysLeavesOldGroupUntouchedAndSecondStartIsNoOp()
	{
		assertEquals("shoppingrun", ShoppingRunConfig.GROUP);
		MemoryStore store = new MemoryStore();
		store.setGlobal(ConfigMigration.OLD_GROUP, ShoppingRunConfig.KEY_SHOP_ALERT, "true");
		store.setGlobal(ConfigMigration.OLD_GROUP, ShoppingRunConfig.KEY_PATH_STOP, "true");
		store.setGlobal(ConfigMigration.OLD_GROUP, ShoppingRunConfig.KEY_REQUEST_BANNERS, "false");
		store.setProfile(ConfigMigration.OLD_GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE, "{\"lists\":[\"a\"]}");
		store.setProfile(ConfigMigration.OLD_GROUP, "rsprofile.aaa", ShoppingStore.KEY_BANK, "[385,10]");
		store.setProfile(ConfigMigration.OLD_GROUP, "rsprofile.aaa", ShoppingStore.KEY_IMPORTED, "true");
		store.setProfile(ConfigMigration.OLD_GROUP, "rsprofile.aaa", ConfigMigration.KEY_OPEN, "list1");
		store.setProfile(ConfigMigration.OLD_GROUP, "rsprofile.bbb", ShoppingStore.KEY_STATE, "{\"lists\":[\"b\"]}");

		int copied = ConfigMigration.migrateGroup(ConfigMigration.OLD_GROUP, ShoppingRunConfig.GROUP, store);
		assertEquals(8, copied);

		// All global and per-profile keys copied into the new group.
		assertEquals("true", store.getGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_SHOP_ALERT));
		assertEquals("true", store.getGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_PATH_STOP));
		assertEquals("false", store.getGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_REQUEST_BANNERS));
		assertEquals("{\"lists\":[\"a\"]}",
			store.getProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE));
		assertEquals("[385,10]",
			store.getProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_BANK));
		assertEquals("true",
			store.getProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_IMPORTED));
		assertEquals("list1",
			store.getProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ConfigMigration.KEY_OPEN));
		assertEquals("{\"lists\":[\"b\"]}",
			store.getProfile(ShoppingRunConfig.GROUP, "rsprofile.bbb", ShoppingStore.KEY_STATE));

		// Old group is completely untouched.
		assertEquals(3, store.globalKeys(ConfigMigration.OLD_GROUP).size());
		assertEquals("true", store.getGlobal(ConfigMigration.OLD_GROUP, ShoppingRunConfig.KEY_SHOP_ALERT));
		assertEquals("{\"lists\":[\"a\"]}",
			store.getProfile(ConfigMigration.OLD_GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE));
		assertEquals("{\"lists\":[\"b\"]}",
			store.getProfile(ConfigMigration.OLD_GROUP, "rsprofile.bbb", ShoppingStore.KEY_STATE));

		// User changes a setting and list in the new group; a second start must be a no-op.
		store.setGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_SHOP_ALERT, "false");
		store.setProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE, "{\"lists\":[\"new\"]}");
		assertEquals(0, ConfigMigration.migrateGroup(ConfigMigration.OLD_GROUP, ShoppingRunConfig.GROUP, store));
		assertEquals("false", store.getGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_SHOP_ALERT));
		assertEquals("{\"lists\":[\"new\"]}",
			store.getProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE));
	}

	@Test
	public void configMigrationSkipsWhenNewGroupAlreadyHasKeysAndHandlesUntouchedDefaults()
	{
		// Already has a list in the new group -> no-op.
		MemoryStore existing = new MemoryStore();
		existing.setGlobal(ConfigMigration.OLD_GROUP, ShoppingRunConfig.KEY_SHOP_ALERT, "true");
		existing.setProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE, "{\"lists\":[\"mine\"]}");
		assertEquals(0, ConfigMigration.migrateGroup(ConfigMigration.OLD_GROUP, ShoppingRunConfig.GROUP, existing));
		assertNull(existing.getGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_SHOP_ALERT));

		// RuneLite's untouched default @ConfigItem entries before startUp -> migrates once, then no-op.
		MemoryStore defaults = new MemoryStore();
		defaults.setGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_SHOP_ALERT, "false");
		defaults.setGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_PATH_STOP, "false");
		defaults.setGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_REQUEST_BANNERS, "true");
		defaults.setGlobal(ConfigMigration.OLD_GROUP, ShoppingRunConfig.KEY_SHOP_ALERT, "true");
		defaults.setProfile(ConfigMigration.OLD_GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE, "{\"lists\":[\"old\"]}");

		assertEquals(2, ConfigMigration.migrateGroup(ConfigMigration.OLD_GROUP, ShoppingRunConfig.GROUP, defaults));
		assertEquals("true", defaults.getGlobal(ShoppingRunConfig.GROUP, ShoppingRunConfig.KEY_SHOP_ALERT));
		assertEquals("{\"lists\":[\"old\"]}",
			defaults.getProfile(ShoppingRunConfig.GROUP, "rsprofile.aaa", ShoppingStore.KEY_STATE));
		assertEquals(0, ConfigMigration.migrateGroup(ConfigMigration.OLD_GROUP, ShoppingRunConfig.GROUP, defaults));
	}
}
