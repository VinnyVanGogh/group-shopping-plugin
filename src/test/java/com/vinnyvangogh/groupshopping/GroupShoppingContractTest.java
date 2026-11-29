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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.runelite.client.events.PluginMessage;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The Group Shopping contract, v1 (GIM Utilities docs/contracts/group-shopping-v1.md), from this side: every message
 * this plugin sends matches its fixture in src/test/resources/contracts/group-shopping-v1 (copied byte for byte from
 * GIM, which runs the same files), and every GIM message reads as the contract says.
 */
public class GroupShoppingContractTest
{
	private static final Gson GSON = new GsonBuilder().serializeNulls().create();

	private final List<PluginMessage> sent = new ArrayList<>();
	private final ShoppingBridge bridge = new ShoppingBridge(o -> sent.add((PluginMessage) o));

	private static JsonObject fixture(String name)
	{
		String path = "/contracts/group-shopping-v1/" + name + ".json";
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

	private void matches(String fixture, PluginMessage m)
	{
		JsonObject want = fixture(fixture);
		assertEquals(want.get("namespace").getAsString(), m.getNamespace());
		assertEquals(want.get("name").getAsString(), m.getName());
		JsonElement got = GSON.toJsonTree(m.getData());
		assertEquals("fixture " + fixture + " differs; we send:\n" + GSON.toJson(got), want.get("data"), got);
	}

	private void matches(String fixture, String name, Map<String, Object> data)
	{
		bridge.send(name, data);
		matches(fixture, sent.remove(sent.size() - 1));
	}

	/** GIM's message as it arrives on the bus, numbers as Gson reads them (doubles). */
	private static PluginMessage incoming(String fixture)
	{
		JsonObject f = fixture(fixture);
		Map<String, Object> data = GSON.fromJson(f.get("data"), new TypeToken<Map<String, Object>>()
		{
		}.getType());
		return new PluginMessage(f.get("namespace").getAsString(), f.get("name").getAsString(), data);
	}

	// ---- What we send ----

	@Test
	public void readyRequestAndByeMatchTheirFixtures()
	{
		matches("ready", ShoppingBridge.READY, ShoppingBridge.ready("1.0.0"));
		matches("request", ShoppingBridge.REQUEST, ShoppingBridge.request());
		matches("bye-from-group-shopping", ShoppingBridge.BYE, ShoppingBridge.bye());
	}

	@Test
	public void sendCarriesThePartyPayloadUnchanged()
	{
		String payload = "{\"v\":1,\"k\":\"shop\",\"id\":\"l1\",\"name\":\"cox\",\"by\":\"Ember\",\"at\":1764000000000}";
		matches("send", ShoppingBridge.SEND, ShoppingBridge.send(payload));
	}

	@Test
	public void storeCarriesTheSavedStateAsJsonText()
	{
		ShoppingSync empty = new ShoppingSync(GSON, p -> { }, () -> { });
		matches("store", ShoppingBridge.STORE, ShoppingBridge.store(GSON.toJson(empty.toCache())));
	}

	@Test
	public void requestEventsMatchTheirFixtures()
	{
		java.util.Map<Integer, Integer> items = new java.util.LinkedHashMap<>();
		items.put(385, 500);
		items.put(2434, 20);
		RequestList r = RequestList.create("Fire cape", items, "Ember", 1764000000000L);
		java.util.function.IntFunction<String> names = id -> id == 385 ? "Shark" : "Prayer potion(4)";
		matches("event-made", ShoppingBridge.EVENT,
			ShoppingBridge.event(RequestBoard.made(r, names, 1764000000000L)));

		RequestList moss = RequestList.create("Fire cape", items, "Moss", 1764000000000L);
		matches("event-claimed", ShoppingBridge.EVENT,
			ShoppingBridge.event(RequestBoard.claimed(moss, 385, "Shark", "Ember", 1764000000000L)));
	}

	@Test
	public void theServiceSendsTheMadeEventWhenARequestIsAdded()
	{
		ShoppingService s = new ShoppingService(GSON, bridge, () -> { });
		s.snapshot(ShoppingBridge.snapshot(incoming("snapshot").getData()));
		assertTrue(s.addRequest("Fire cape", Collections.singletonMap(385, 500)));
		PluginMessage event = sent.stream().filter(m -> m.getName().equals(ShoppingBridge.EVENT)).findFirst()
			.orElseThrow(AssertionError::new);
		assertEquals("Ember", event.getData().get("member"));
		assertEquals(1, event.getData().get("kind"));
	}

	// ---- What GIM sends ----

	@Test
	public void ourOwnMessagesAndOtherNamespacesAreIgnored()
	{
		assertTrue(ShoppingBridge.fromGim(incoming("hello")));
		assertFalse(ShoppingBridge.fromGim(incoming("ready")));
		assertFalse(ShoppingBridge.fromGim(new PluginMessage("shortestpath", "path",
			Collections.singletonMap("source", "gim-utilities"))));
	}

	@Test
	public void snapshotReadsMembersSyncingAndEverySource()
	{
		ShoppingBridge.Snapshot s = ShoppingBridge.snapshot(incoming("snapshot").getData());
		assertEquals("Ember", s.self);
		assertEquals(Arrays.asList("Ember", "Moss"), s.members);
		assertTrue(s.syncing);
		assertEquals(3, s.sources.size());
		assertEquals("storage", s.sources.get(2).where);
		assertEquals(Integer.valueOf(250000), s.sources.get(2).items.get(995));
		ShopAllocation.Holdings h = ShopAllocation.Holdings.from(s.sources);
		assertEquals(12L, h.total(385));
		assertEquals(250000L, h.total(995));
	}

	@Test
	public void aMalformedSnapshotReadsAsEmptyNotACrash()
	{
		ShoppingBridge.Snapshot s = ShoppingBridge.snapshot(Collections.singletonMap("members", "nope"));
		assertEquals("", s.self);
		assertTrue(s.members.isEmpty());
		assertFalse(s.syncing);
	}

	@Test
	public void partyRestoreAddAndOpenRead()
	{
		Map<String, Object> party = incoming("party").getData();
		assertEquals("Moss", party.get("member"));
		assertTrue(ShoppingSync.isShopping(ShoppingBridge.payload(party)));

		assertNotNull(ShoppingBridge.cache(incoming("restore").getData()));
		assertNull(ShoppingBridge.cache(incoming("restore-empty").getData()));

		ShoppingBridge.Add list = ShoppingBridge.add(incoming("add-list").getData());
		assertTrue(list.list);
		assertEquals(4151, list.itemId);
		assertEquals("Abyssal whip", list.itemName);
		ShoppingBridge.Add req = ShoppingBridge.add(incoming("add-request").getData());
		assertFalse(req.list);
		assertEquals(1, req.quantity);

		assertEquals("lists", incoming("open").getData().get("view"));
		assertEquals(ShoppingBridge.JOINED, incoming("joined").getName());
		assertEquals(ShoppingBridge.BYE, incoming("bye").getName());
	}

	@Test
	public void restoreBringsBackHistoryAndOnlyThenAreStoresSent()
	{
		ShoppingService s = new ShoppingService(GSON, bridge, () -> { });
		s.snapshot(ShoppingBridge.snapshot(incoming("snapshot").getData()));
		// Before GIM's saved state arrives, a change must not overwrite it.
		assertTrue(s.addShoppingList("cox", "", Collections.emptyList(), Arrays.asList("Ember"),
			Collections.singletonMap(385, 5)));
		assertTrue(sent.stream().noneMatch(m -> m.getName().equals(ShoppingBridge.STORE)));

		ShoppingService fresh = new ShoppingService(GSON, bridge, () -> { });
		fresh.snapshot(ShoppingBridge.snapshot(incoming("snapshot").getData()));
		fresh.restore(ShoppingBridge.cache(incoming("restore").getData()));
		assertEquals(1, fresh.shopping().history().size());
		assertTrue(fresh.addShoppingList("cox", "", Collections.emptyList(), Arrays.asList("Ember"),
			Collections.singletonMap(385, 5)));
		assertTrue(sent.stream().anyMatch(m -> m.getName().equals(ShoppingBridge.STORE)));
	}

	@Test
	public void theGearTabsAddMakesAListForThisPlayerAlone()
	{
		ShoppingService s = new ShoppingService(GSON, bridge, () -> { });
		s.snapshot(ShoppingBridge.snapshot(incoming("snapshot").getData()));
		s.add(ShoppingBridge.add(incoming("add-list").getData()));
		assertEquals(1, s.shopping().active().size());
		assertEquals("Abyssal whip", s.shopping().active().get(0).name);
		s.add(ShoppingBridge.add(incoming("add-request").getData()));
		assertEquals(1, s.shopping().requests().size());
	}

	@Test
	public void eventsNeverSpeakForAnotherKind()
	{
		assertNull(ShoppingBridge.event(GroupEvent.of(GroupEvent.Type.REQUEST, 1, "Ember").number(9).build()));
		assertNull(ShoppingBridge.event(GroupEvent.of(GroupEvent.Type.REQUEST, 1, "").number(1).build()));
	}

	@Test
	public void gimsSettingsAreCopiedOnceAndOursWin()
	{
		Map<String, String> gim = new java.util.HashMap<>();
		gim.put(GroupShoppingConfig.KEY_SHOP_ALERT, "true");
		gim.put(GroupShoppingConfig.KEY_PATH_STOP, "true");
		Map<String, String> ours = new java.util.HashMap<>();
		ours.put(GroupShoppingConfig.KEY_PATH_STOP, "false");
		int n = ConfigMigration.copy(ConfigMigration.KEYS, gim::get, ours::get, ours::put);
		assertEquals(1, n);
		assertEquals("true", ours.get(GroupShoppingConfig.KEY_SHOP_ALERT));
		assertEquals("false", ours.get(GroupShoppingConfig.KEY_PATH_STOP));
		assertEquals(0, ConfigMigration.copy(ConfigMigration.KEYS, gim::get, ours::get, ours::put));
	}
}
