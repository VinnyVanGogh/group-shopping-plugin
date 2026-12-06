package com.vinnyvangogh.shoppingrun;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Shopping Run on its own: no other plugin, lists kept in its own config per RuneScape profile, group lists over
 * its own party message, solo lists never leaving the client, the public API round trip and the one-time import.
 */
public class StandaloneTest
{
	private static final Gson GSON = new Gson();
	private static final String EMBER = "Ember";
	private static final String MOSS = "Moss";

	/** Config as RuneLite keeps it: profile, then key. */
	static final class Prefs implements ShoppingStore.Prefs
	{
		final Map<String, String> values = new HashMap<>();

		@Override
		public String get(String profile, String key)
		{
			return values.get(profile + "." + key);
		}

		@Override
		public void set(String profile, String key, String value)
		{
			values.put(profile + "." + key, value);
		}
	}

	/** One client: its service and everything it sent. */
	static final class Client implements ShoppingService.Out
	{
		final List<String> party = new ArrayList<>();
		final List<String> apiNamespaces = new ArrayList<>();
		final List<String> apiNames = new ArrayList<>();
		final List<Map<String, Object>> apiData = new ArrayList<>();
		final List<String> banners = new ArrayList<>();
		final ShoppingService service;
		final String name;

		Client(String name, Prefs prefs)
		{
			this.name = name;
			this.service = new ShoppingService(GSON, this, new ShoppingStore(prefs));
		}

		@Override
		public void party(String payload)
		{
			party.add(payload);
		}

		@Override
		public void api(String namespace, String name, Map<String, Object> data)
		{
			apiNamespaces.add(namespace);
			apiNames.add(name);
			apiData.add(data);
		}

		@Override
		public void banner(String text)
		{
			banners.add(text);
		}

		@Override
		public void changed()
		{
		}

		Client login(String profile, boolean inParty, String... members)
		{
			service.openProfile(profile);
			service.group(name, inParty, Arrays.asList(members));
			return this;
		}

		void tick()
		{
			service.tick(GAME, null, s -> { }, false);
		}

		/** A tick, and whatever it sent reaches {@code to}. */
		void tickTo(Client... to)
		{
			tick();
			for (String p : party)
			{
				for (Client c : to)
				{
					c.service.party(name, p);
				}
			}
			party.clear();
		}

		Map<String, Object> last(String event)
		{
			for (int i = apiNames.size() - 1; i >= 0; i--)
			{
				if (apiNames.get(i).equals(event))
				{
					return apiData.get(i);
				}
			}
			return null;
		}

		Map<String, Object> last(String namespace, String event)
		{
			for (int i = apiNames.size() - 1; i >= 0; i--)
			{
				if (apiNamespaces.get(i).equals(namespace) && apiNames.get(i).equals(event))
				{
					return apiData.get(i);
				}
			}
			return null;
		}

		List<ShoppingList> lists()
		{
			return service.shopping().active();
		}
	}

	static final ShoppingService.Game GAME = new ShoppingService.Game()
	{
		@Override
		public Map<String, Integer> levels()
		{
			return Collections.emptyMap();
		}

		@Override
		public QuestProgress quests(Set<String> wanted)
		{
			return QuestProgress.of(Collections.emptyList(), Collections.emptyList());
		}

		@Override
		public ShoppingService.ItemInfo item(int id)
		{
			return null;
		}
	};

	private static Map<Integer, Integer> items(int... idQty)
	{
		Map<Integer, Integer> m = new HashMap<>();
		for (int i = 0; i < idQty.length; i += 2)
		{
			m.put(idQty[i], idQty[i + 1]);
		}
		return m;
	}

	private static boolean mentions(List<String> payloads, String id)
	{
		return payloads.stream().anyMatch(p -> p.contains("\"id\":\"" + id + "\""));
	}

	// ---- Works alone, and keeps its lists ----

	@Test
	public void withNoPartyASoloListIsMadeAndSurvivesARestart()
	{
		Prefs prefs = new Prefs();
		Client a = new Client(EMBER, prefs).login("p1", false);
		assertEquals(Collections.singletonList(EMBER), a.service.members());
		assertTrue(a.service.addShoppingList("Ropes", "", Collections.emptyList(), Collections.emptyList(),
			items(954, 3), true));
		assertTrue(a.service.addRequest("Fire cape", items(385, 50)));
		a.tick();
		assertNotNull("the tick wrote the book", prefs.get("p1", ShoppingStore.KEY_STATE));

		Client again = new Client(EMBER, prefs).login("p1", false);
		assertEquals(1, again.lists().size());
		ShoppingList l = again.lists().get(0);
		assertEquals("Ropes", l.name);
		assertTrue(l.solo);
		assertEquals(Integer.valueOf(3), l.items.get(954));
		assertEquals(1, again.service.shopping().requests().size());
	}

	@Test
	public void eachProfileKeepsItsOwnBook()
	{
		Prefs prefs = new Prefs();
		Client a = new Client(EMBER, prefs).login("p1", false);
		a.service.addShoppingList("Mine", "", Collections.emptyList(), Collections.emptyList(), items(954, 1), true);
		a.service.openProfile("p2");
		assertTrue(a.lists().isEmpty());
		a.service.openProfile("p1");
		assertEquals("Mine", a.lists().get(0).name);
	}

	@Test
	public void loggedOutNothingIsMade()
	{
		Client a = new Client("", new Prefs());
		assertFalse(a.service.addShoppingList("Ropes", "", Collections.emptyList(), Collections.emptyList(),
			items(954, 1), true));
		a.service.api(ShoppingApi.CREATE_LIST, ShoppingRunContractTest.incoming("create-list-solo").getData());
		assertEquals(ShoppingApi.LOGGED_OUT, a.last(ShoppingApi.REFUSED).get("reason"));
		assertEquals("qr-1", a.last(ShoppingApi.REFUSED).get("ref"));
	}

	// ---- Solo lists never leave the client ----

	@Test
	public void aSoloListIsNeverSentEvenWhenSomeoneJoins()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		a.service.addShoppingList("Mine", "", Collections.emptyList(), Collections.emptyList(), items(954, 1), true);
		String id = a.lists().get(0).id;
		a.service.renameShoppingList(id, "Still mine");
		a.service.joined();
		a.tick();
		assertFalse("a solo list was sent: " + a.party, mentions(a.party, id));
		assertTrue("no quest progress goes for a solo list alone", a.party.isEmpty());
	}

	@Test
	public void aSoloListArrivingFromThePartyIsDropped()
	{
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		ShoppingList solo = ShoppingList.createSolo("Theirs", "", Collections.emptyList(), items(954, 1), EMBER, 1);
		b.service.party(EMBER, ShoppingCodec.encode(GSON, solo));
		assertTrue(b.lists().isEmpty());
	}

	@Test
	public void aSharedSoloListGoesToTheParty()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		a.service.addShoppingList("Mine", "", Collections.emptyList(), Collections.emptyList(), items(954, 1), true);
		a.tickTo(b);
		assertTrue(b.lists().isEmpty());
		String id = a.lists().get(0).id;
		assertTrue(a.service.shareShoppingList(id));
		assertFalse(a.lists().get(0).solo);
		a.tickTo(b);
		assertEquals(1, b.lists().size());
		assertEquals(Arrays.asList(EMBER, MOSS), b.lists().get(0).members);
		assertFalse(b.lists().get(0).solo);
		// Sharing twice changes nothing.
		assertFalse(a.service.shareShoppingList(id));
	}

	// ---- Group sync over the party ----

	@Test
	public void aGroupListEditOnOneMemberShowsOnTheOther()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		Client b = new Client(MOSS, new Prefs()).login("p2", true, EMBER, MOSS);
		assertEquals(Arrays.asList(EMBER, MOSS), a.service.members());
		a.service.addShoppingList("Raid", "", Collections.emptyList(), Arrays.asList(EMBER, MOSS), items(385, 20),
			false);
		a.tickTo(b);
		assertEquals("Raid", b.lists().get(0).name);
		String id = b.lists().get(0).id;
		assertTrue(b.service.renameShoppingList(id, "Raid supplies"));
		b.tickTo(a);
		assertEquals("Raid supplies", a.lists().get(0).name);
		// B's copy was kept in B's own book too.
		assertEquals(ShoppingApi.LIST_CHANGED, b.apiNames.get(b.apiNames.size() - 1));
	}

	@Test
	public void outOfAPartyGroupListsWaitAndGoOnJoining()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		a.service.addShoppingList("Raid", "", Collections.emptyList(), Collections.singletonList(EMBER),
			items(385, 20), false);
		a.tick();
		assertTrue(a.party.isEmpty());
		a.service.group(EMBER, true, Arrays.asList(EMBER, MOSS));
		a.tickTo(b);
		assertEquals(1, b.lists().size());
	}

	@Test
	public void aMembersRequestShowsABannerAndAnEvent()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		a.service.addRequest("Fire cape", items(385, 50));
		a.tickTo(b);
		assertEquals(1, b.service.shopping().requests().size());
		assertEquals(1, b.banners.size());
		assertTrue(b.banners.get(0), b.banners.get(0).startsWith("Ember made a request, 'Fire cape'"));
		Map<String, Object> made = b.last(ShoppingApi.REQUEST_MADE);
		assertEquals(Boolean.FALSE, made.get("own"));
		assertEquals(EMBER, made.get("member"));

		String id = b.service.shopping().requests().get(0).id;
		assertTrue(b.service.claimRequest(id, 385, true));
		b.tickTo(a);
		assertEquals(1, a.banners.size());
		assertEquals(385, a.last(ShoppingApi.REQUEST_CLAIMED).get("itemId"));

		assertTrue(a.service.closeRequestItem(id, 385));
		assertEquals(Boolean.TRUE, a.last(ShoppingApi.REQUEST_DONE).get("own"));
		a.tickTo(b);
		assertNotNull(b.last(ShoppingApi.REQUEST_DONE));
	}

	@Test
	public void bannersCanBeTurnedOff()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		b.service.banners(false);
		a.service.addRequest("Fire cape", items(385, 50));
		a.tickTo(b);
		assertTrue(b.banners.isEmpty());
		assertNotNull("callers still hear of it", b.last(ShoppingApi.REQUEST_MADE));
	}

	@Test
	public void aMemberCannotSpeakForAnother()
	{
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		GroupEvent forged = GroupEvent.of(GroupEvent.Type.REQUEST, 1, "Someone").text("x")
			.number(RequestBoard.KIND_MADE).build();
		b.service.party(EMBER, ShoppingCodec.encode(GSON, forged));
		assertTrue(b.banners.isEmpty());
		assertNull(b.last(ShoppingApi.REQUEST_MADE));
	}

	@Test
	public void ownPayloadsEchoedBackAreIgnored()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		a.service.addRequest("Fire cape", items(385, 50));
		a.tick();
		int events = a.apiNames.size();
		for (String p : new ArrayList<>(a.party))
		{
			a.service.party(EMBER, p);
		}
		assertTrue(a.banners.isEmpty());
		assertEquals(events, a.apiNames.size());
	}

	// ---- The public API ----

	@Test
	public void createListAnswersWithListChangedCarryingTheRef()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		a.service.api(ShoppingApi.CREATE_LIST, ShoppingRunContractTest.incoming("create-list-solo").getData());
		Map<String, Object> e = a.last(ShoppingApi.LIST_CHANGED);
		assertEquals("qr-1", e.get("ref"));
		assertEquals(Boolean.TRUE, e.get("solo"));
		assertEquals("Dragon Slayer I", e.get("name"));
		assertEquals(3, ((Map<?, ?>) e.get("items")).size());
		assertTrue(a.lists().get(0).solo);
	}

	@Test
	public void createListForTheGroupSendsIt()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		Client b = new Client(MOSS, new Prefs()).login("p1", true, EMBER, MOSS);
		a.service.api(ShoppingApi.CREATE_LIST, ShoppingRunContractTest.incoming("create-list-group").getData());
		assertEquals(Boolean.FALSE, a.last(ShoppingApi.LIST_CHANGED).get("solo"));
		assertEquals("gear-7", a.last(ShoppingApi.LIST_CHANGED).get("ref"));
		a.tickTo(b);
		assertEquals("Raid supplies", b.lists().get(0).name);
		// A change the party brought is an event too, with no ref.
		assertNull(b.last(ShoppingApi.LIST_CHANGED).get("ref"));
	}

	@Test
	public void addItemsByNameMakesTheListOnceThenAddsToIt()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		Map<String, Object> add = ShoppingRunContractTest.incoming("add-items").getData();
		a.service.api(ShoppingApi.ADD_ITEMS, add);
		a.service.api(ShoppingApi.ADD_ITEMS, add);
		assertEquals(1, a.lists().size());
		assertEquals(Integer.valueOf(10), a.lists().get(0).items.get(385));
		assertEquals("gear-8", a.last(ShoppingApi.LIST_CHANGED).get("ref"));
		assertNull(a.last(ShoppingApi.REFUSED));
	}

	@Test
	public void addItemsByIdOrRefused()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		a.service.addShoppingList("Mine", "", Collections.emptyList(), Collections.emptyList(), items(954, 1), true);
		String id = a.lists().get(0).id;
		Map<String, Object> add = new HashMap<>();
		add.put("listId", id);
		add.put("items", Collections.singletonMap("954", 2.0));
		a.service.api(ShoppingApi.ADD_ITEMS, add);
		assertEquals(Integer.valueOf(3), a.lists().get(0).items.get(954));

		add.put("listId", "nosuch");
		a.service.api(ShoppingApi.ADD_ITEMS, add);
		assertEquals(ShoppingApi.NO_LIST, a.last(ShoppingApi.REFUSED).get("reason"));

		Map<String, Object> empty = new HashMap<>();
		empty.put("name", "x");
		a.service.api(ShoppingApi.ADD_ITEMS, empty);
		assertEquals(ShoppingApi.NO_ITEMS, a.last(ShoppingApi.REFUSED).get("reason"));
	}

	@Test
	public void requestAnswersWithRequestMade()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		a.service.api(ShoppingApi.REQUEST, ShoppingRunContractTest.incoming("request").getData());
		Map<String, Object> made = a.last(ShoppingApi.REQUEST_MADE);
		assertEquals("ask-1", made.get("ref"));
		assertEquals(Boolean.TRUE, made.get("own"));
		assertEquals(a.service.shopping().requests().get(0).id, made.get("requestId"));
		// Out of a party nothing is sent.
		a.tick();
		assertTrue(a.party.isEmpty());
	}

	@Test
	public void newNamespaceRoundTrips()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		a.service.api(ShoppingApi.NAMESPACE, ShoppingApi.CREATE_LIST,
			ShoppingRunContractTest.incoming("create-list-solo").getData());
		assertEquals(ShoppingApi.NAMESPACE, a.apiNamespaces.get(a.apiNamespaces.size() - 1));
		assertEquals(ShoppingApi.LIST_CHANGED, a.apiNames.get(a.apiNames.size() - 1));
		assertEquals(ShoppingApi.SOURCE, a.apiData.get(a.apiData.size() - 1).get("source"));
		assertEquals("qr-1", a.apiData.get(a.apiData.size() - 1).get("ref"));

		a.service.api(ShoppingApi.NAMESPACE, ShoppingApi.REQUEST,
			ShoppingRunContractTest.incoming("request").getData());
		assertEquals(ShoppingApi.NAMESPACE, a.apiNamespaces.get(a.apiNamespaces.size() - 1));
		assertEquals(ShoppingApi.REQUEST_MADE, a.apiNames.get(a.apiNames.size() - 1));
		assertEquals(ShoppingApi.SOURCE, a.apiData.get(a.apiData.size() - 1).get("source"));
		assertEquals("ask-1", a.apiData.get(a.apiData.size() - 1).get("ref"));
	}

	@Test
	public void aliasNamespaceGetsAnswersOnTheOldNamespace()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		a.service.api(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.CREATE_LIST,
			ShoppingRunContractTest.incoming("create-list-solo").getData());
		assertEquals(ShoppingApi.LEGACY_NAMESPACE, a.apiNamespaces.get(a.apiNamespaces.size() - 1));
		assertEquals(ShoppingApi.LIST_CHANGED, a.apiNames.get(a.apiNames.size() - 1));
		assertEquals(ShoppingApi.LEGACY_SOURCE_SELF, a.apiData.get(a.apiData.size() - 1).get("source"));
		assertEquals("qr-1", a.apiData.get(a.apiData.size() - 1).get("ref"));

		a.service.api(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.REQUEST,
			ShoppingRunContractTest.incoming("request").getData());
		assertEquals(ShoppingApi.LEGACY_NAMESPACE, a.apiNamespaces.get(a.apiNamespaces.size() - 1));
		assertEquals(ShoppingApi.REQUEST_MADE, a.apiNames.get(a.apiNames.size() - 1));
		assertEquals(ShoppingApi.LEGACY_SOURCE_SELF, a.apiData.get(a.apiData.size() - 1).get("source"));
		assertEquals("ask-1", a.apiData.get(a.apiData.size() - 1).get("ref"));

		// A refusal on the alias namespace also answers on the alias namespace.
		Map<String, Object> bad = new HashMap<>();
		bad.put("ref", "old-bad");
		bad.put("name", "Empty");
		a.service.api(ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.ADD_ITEMS, bad);
		assertEquals(ShoppingApi.LEGACY_NAMESPACE, a.apiNamespaces.get(a.apiNamespaces.size() - 1));
		assertEquals(ShoppingApi.REFUSED, a.apiNames.get(a.apiNames.size() - 1));
		assertEquals(ShoppingApi.LEGACY_SOURCE_SELF, a.apiData.get(a.apiData.size() - 1).get("source"));
		assertEquals("old-bad", a.apiData.get(a.apiData.size() - 1).get("ref"));

		// Subsequent request on the new namespace answers on the new namespace.
		a.service.api(ShoppingApi.NAMESPACE, ShoppingApi.ADD_ITEMS,
			ShoppingRunContractTest.incoming("add-items").getData());
		assertEquals(ShoppingApi.NAMESPACE, a.apiNamespaces.get(a.apiNamespaces.size() - 1));
		assertEquals(ShoppingApi.LIST_CHANGED, a.apiNames.get(a.apiNames.size() - 1));
		assertEquals(ShoppingApi.SOURCE, a.apiData.get(a.apiData.size() - 1).get("source"));
	}

	private static void assertOnBothNamespaces(Client c, String event, java.util.function.Consumer<Map<String, Object>> check)
	{
		String[][] pairs = {{ShoppingApi.NAMESPACE, ShoppingApi.SOURCE},
			{ShoppingApi.LEGACY_NAMESPACE, ShoppingApi.LEGACY_SOURCE_SELF}};
		for (String[] pair : pairs)
		{
			Map<String, Object> got = c.last(pair[0], event);
			assertNotNull(event + " on " + pair[0], got);
			assertEquals(pair[1], got.get("source"));
			assertNull(got.get("ref"));
			check.accept(got);
		}
	}

	@Test
	public void unsolicitedEventsReachSubscribersOnBothNamespaces()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", true, EMBER, MOSS);
		Client b = new Client(MOSS, new Prefs()).login("p2", true, EMBER, MOSS);

		// User edits a list (unsolicited) -> subscribers on both namespaces get listChanged.
		a.service.addShoppingList("Raid", "", Collections.emptyList(), Arrays.asList(EMBER, MOSS), items(385, 20),
			false);
		assertOnBothNamespaces(a, ShoppingApi.LIST_CHANGED, e -> assertEquals("Raid", e.get("name")));

		// Party list update -> subscribers on both namespaces get listChanged.
		a.tickTo(b);
		assertOnBothNamespaces(b, ShoppingApi.LIST_CHANGED, e -> assertEquals("Raid", e.get("name")));

		// User makes a request (unsolicited) and party member receives it -> both namespaces get requestMade.
		a.service.addRequest("Fire cape", items(385, 50));
		assertOnBothNamespaces(a, ShoppingApi.REQUEST_MADE, e -> assertEquals(Boolean.TRUE, e.get("own")));
		a.tickTo(b);
		assertOnBothNamespaces(b, ShoppingApi.REQUEST_MADE, e ->
		{
			assertEquals(Boolean.FALSE, e.get("own"));
			assertEquals(EMBER, e.get("member"));
		});

		// Claim (local + party) -> both namespaces get requestClaimed.
		String reqId = b.service.shopping().requests().get(0).id;
		assertTrue(b.service.claimRequest(reqId, 385, true));
		assertOnBothNamespaces(b, ShoppingApi.REQUEST_CLAIMED, e ->
		{
			assertEquals(Boolean.TRUE, e.get("own"));
			assertEquals(385, e.get("itemId"));
		});
		b.tickTo(a);
		assertOnBothNamespaces(a, ShoppingApi.REQUEST_CLAIMED, e ->
		{
			assertEquals(Boolean.FALSE, e.get("own"));
			assertEquals(385, e.get("itemId"));
		});

		// Request done (local + party) -> both namespaces get requestDone.
		assertTrue(a.service.closeRequestItem(reqId, 385));
		assertOnBothNamespaces(a, ShoppingApi.REQUEST_DONE, e -> assertEquals(Boolean.TRUE, e.get("own")));
		a.tickTo(b);
		assertOnBothNamespaces(b, ShoppingApi.REQUEST_DONE, e -> assertEquals(Boolean.FALSE, e.get("own")));
	}

	// ---- The one-time import ----

	@Test
	public void theImportRunsOnceAndNeverDuplicates()
	{
		Prefs prefs = new Prefs();
		Client a = new Client(EMBER, prefs).login("p1", false);
		assertTrue(a.service.wantsImport());
		String cache = ShoppingApi.legacyRestore(ShoppingRunContractTest.incoming("legacy-restore").getData());
		assertTrue(a.service.importLegacy(cache));
		assertEquals(1, a.lists().size());
		assertEquals("cox", a.lists().get(0).name);
		assertFalse(a.service.wantsImport());
		assertFalse("a second restore is not read", a.service.importLegacy(cache));
		assertEquals(1, a.lists().size());

		Client restarted = new Client(EMBER, prefs).login("p1", false);
		assertFalse(restarted.service.wantsImport());
		assertFalse(restarted.service.importLegacy(cache));
		assertEquals(1, restarted.lists().size());
	}

	@Test
	public void anEmptyRestoreStillCountsAsTheImport()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		assertTrue(a.service.importLegacy(null));
		assertFalse(a.service.wantsImport());
		assertTrue(a.lists().isEmpty());
	}

	@Test
	public void noImportBeforeAProfileIsKnown()
	{
		Client a = new Client(EMBER, new Prefs());
		assertFalse(a.service.wantsImport());
		assertFalse(a.service.importLegacy("{}"));
	}

	@Test
	public void ownContainersCountAsHeld()
	{
		Client a = new Client(EMBER, new Prefs()).login("p1", false);
		a.service.holding("Bank", items(385, 7));
		assertEquals(1, a.service.sources().size());
		assertEquals(EMBER, a.service.sources().get(0).member);
		a.service.holding("Bank", null);
		assertTrue(a.service.sources().isEmpty());
	}
}
