package com.vinnyvangogh.groupshopping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Needed items are judged from the last bank the player saw (kept between sessions), their inventory and their worn
 * items: not only once the bank is open. Opening the bank re-checks, once per open.
 */
public class BankMemoryTest
{
	private static final String EMBER = "Ember";
	private static final int GLOVES = 1059;

	private static Map<Integer, Integer> items(int... idQty)
	{
		Map<Integer, Integer> m = new HashMap<>();
		for (int i = 0; i < idQty.length; i += 2)
		{
			m.put(idQty[i], idQty[i + 1]);
		}
		return m;
	}

	private static StandaloneTest.Client client(StandaloneTest.Prefs prefs, String profile)
	{
		StandaloneTest.Client c = new StandaloneTest.Client(EMBER, prefs).login(profile, false);
		c.service.named(GLOVES, "Leather gloves");
		return c;
	}

	private static ShoppingBoard.Card card(StandaloneTest.Client c)
	{
		return ShoppingBoard.of(c.service.shopping().active(), c.service.inputs()).get(0);
	}

	private static long stillNeeded(StandaloneTest.Client c)
	{
		return card(c).rows.get(0).line.stillNeeded();
	}

	private static void tick(StandaloneTest.Client c, List<String> said)
	{
		c.service.tick(StandaloneTest.GAME, null, said::add, false);
	}

	/** A first session that saw a bank holding gloves and made a list needing them. */
	private static StandaloneTest.Prefs sessionWithGlovesInBank()
	{
		StandaloneTest.Prefs prefs = new StandaloneTest.Prefs();
		StandaloneTest.Client first = client(prefs, "p1");
		assertTrue(first.service.addShoppingList("Gear", "", Collections.emptyList(), Collections.emptyList(),
			items(GLOVES, 1), true));
		first.service.holding("Bank", items(GLOVES, 1));
		tick(first, new ArrayList<>());
		return prefs;
	}

	@Test
	public void anItemInTheSavedBankIsNotFlaggedBeforeTheBankOpens()
	{
		StandaloneTest.Prefs prefs = sessionWithGlovesInBank();
		assertNotNull("the bank was saved for this profile", prefs.get("p1", ShoppingStore.KEY_BANK));

		StandaloneTest.Client again = client(prefs, "p1");
		again.service.holding("Inventory", Collections.emptyMap());
		List<String> said = new ArrayList<>();
		tick(again, said);

		assertTrue(again.service.bankSeen());
		assertEquals(0, stillNeeded(again));
		assertTrue(card(again).itemsUnknown.isEmpty());
		assertTrue("nothing said until the bank opens", said.isEmpty());
	}

	@Test
	public void afterABankOpenWithoutItTheItemIsFlaggedOnceAndWarnedOncePerOpen()
	{
		StandaloneTest.Prefs prefs = sessionWithGlovesInBank();
		StandaloneTest.Client again = client(prefs, "p1");
		List<String> said = new ArrayList<>();

		// The bank opens and no longer holds them.
		again.service.bankOpened();
		again.service.holding("Bank", Collections.emptyMap());
		tick(again, said);
		assertEquals(1, stillNeeded(again));
		assertEquals(1, said.size());
		assertTrue(said.get(0), said.get(0).contains("Leather gloves"));

		// Later changes and ticks while it stays open do not repeat it.
		again.service.holding("Bank", items(954, 1));
		tick(again, said);
		tick(again, said);
		assertEquals(1, said.size());

		// Closing and opening it again within five minutes, nothing changed: quiet.
		again.service.bankOpened();
		tick(again, said);
		assertEquals(1, said.size());

		// The new snapshot is what the next session starts from.
		StandaloneTest.Client next = client(prefs, "p1");
		assertEquals(1, stillNeeded(next));
	}

	@Test
	public void theSameShortfallIsRepeatedOnlyAfterFiveMinutesAndAChangeAtOnce()
	{
		StandaloneTest.Prefs prefs = sessionWithGlovesInBank();
		StandaloneTest.Client again = client(prefs, "p1");
		long[] now = {1_000_000};
		again.service.clock = () -> now[0];
		List<String> said = new ArrayList<>();
		again.service.holding("Inventory", Collections.emptyMap());
		again.service.bankOpened();
		again.service.holding("Bank", Collections.emptyMap());
		tick(again, said);
		assertEquals(1, said.size());

		now[0] += ShoppingService.MISSING_REPEAT_MS - 1;
		again.service.bankOpened();
		tick(again, said);
		assertEquals(1, said.size());

		now[0] += 1;
		again.service.bankOpened();
		tick(again, said);
		assertEquals(2, said.size());

		// Nothing missing, then missing again: that is a change, said at once.
		again.service.bankOpened();
		again.service.holding("Bank", items(GLOVES, 1));
		tick(again, said);
		assertEquals(2, said.size());
		again.service.bankOpened();
		again.service.holding("Bank", Collections.emptyMap());
		tick(again, said);
		assertEquals(3, said.size());

		// Another item joins the list of missing ones: said at once.
		again.service.addShoppingList("Climb", "", Collections.emptyList(), Collections.emptyList(), items(954, 1),
			true);
		again.service.bankOpened();
		tick(again, said);
		assertEquals(4, said.size());
	}

	@Test
	public void noListsOrAnotherCharacterForgetsWhatWasSaid()
	{
		StandaloneTest.Prefs prefs = sessionWithGlovesInBank();
		StandaloneTest.Client again = client(prefs, "p1");
		List<String> said = new ArrayList<>();
		again.service.holding("Inventory", Collections.emptyMap());
		again.service.bankOpened();
		again.service.holding("Bank", Collections.emptyMap());
		tick(again, said);
		assertEquals(1, said.size());

		// The list is removed, the bank opened, and the same list made again: said at once.
		assertTrue(again.service.removeShoppingList(card(again).list.id));
		again.service.bankOpened();
		tick(again, said);
		again.service.addShoppingList("Gear", "", Collections.emptyList(), Collections.emptyList(), items(GLOVES, 1),
			true);
		again.service.bankOpened();
		tick(again, said);
		assertEquals(2, said.size());

		// Another character with the same shortfall is told too.
		again.service.openProfile("p2");
		again.service.addShoppingList("Gear", "", Collections.emptyList(), Collections.emptyList(), items(GLOVES, 1),
			true);
		again.service.holding("Bank", Collections.emptyMap());
		again.service.bankOpened();
		tick(again, said);
		assertEquals(3, said.size());
	}

	@Test
	public void openingTheBankThatHasEverythingSaysNothing()
	{
		StandaloneTest.Prefs prefs = sessionWithGlovesInBank();
		StandaloneTest.Client again = client(prefs, "p1");
		List<String> said = new ArrayList<>();
		again.service.bankOpened();
		again.service.holding("Bank", items(GLOVES, 1));
		tick(again, said);
		assertTrue(said.isEmpty());
	}

	@Test
	public void noBankEverSeenMeansOneOpenYourBankLineNotEverythingMissing()
	{
		StandaloneTest.Client c = client(new StandaloneTest.Prefs(), "p1");
		c.service.addShoppingList("Gear", "", Collections.emptyList(), Collections.emptyList(), items(GLOVES, 1),
			true);
		c.service.holding("Inventory", Collections.emptyMap());
		List<String> said = new ArrayList<>();
		c.service.bankOpened();
		tick(c, said);

		assertFalse(c.service.bankSeen());
		assertEquals("not judged missing", 0, stillNeeded(c));
		ShoppingBoard.Card card = card(c);
		assertTrue(ShoppingTab.bankUnseen(Collections.singletonList(card), EMBER));
		for (String w : ShoppingTab.warnings(card, EMBER))
		{
			assertFalse("one line above the lists, not one per card: " + w, w.contains(EMBER));
		}
		assertTrue(ShoppingTab.BANK_UNSEEN_TEXT.startsWith("Open your bank once"));
		assertTrue("no missing-items warning before a bank is seen", said.isEmpty());
	}

	@Test
	public void theOpenYourBankLineGoesOnceABankIsSeen()
	{
		StandaloneTest.Client c = client(new StandaloneTest.Prefs(), "p1");
		c.service.addShoppingList("Gear", "", Collections.emptyList(), Collections.emptyList(), items(GLOVES, 1),
			true);
		assertTrue(ShoppingTab.bankUnseen(Collections.singletonList(card(c)), EMBER));
		c.service.holding("Bank", Collections.emptyMap());
		assertFalse(ShoppingTab.bankUnseen(Collections.singletonList(card(c)), EMBER));
		assertEquals(1, stillNeeded(c));
	}

	@Test
	public void eachProfileKeepsItsOwnBank()
	{
		StandaloneTest.Prefs prefs = sessionWithGlovesInBank();
		StandaloneTest.Client other = client(prefs, "p2");
		assertFalse(other.service.bankSeen());
		assertNull(prefs.get("p2", ShoppingStore.KEY_BANK));
		other.service.openProfile("p1");
		assertTrue(other.service.bankSeen());
	}

	@Test
	public void aBankSeenBeforeTheProfileIsKnownIsKeptForThatProfile()
	{
		StandaloneTest.Prefs prefs = new StandaloneTest.Prefs();
		StandaloneTest.Client c = new StandaloneTest.Client(EMBER, prefs);
		c.service.holding("Bank", items(GLOVES, 1));
		c.service.openProfile("p1");
		tick(c, new ArrayList<>());
		assertTrue(c.service.bankSeen());
		assertNotNull(prefs.get("p1", ShoppingStore.KEY_BANK));
	}

	@Test
	public void anUnreadableSavedBankCountsAsNeverSeen()
	{
		StandaloneTest.Prefs prefs = new StandaloneTest.Prefs();
		prefs.set("p1", ShoppingStore.KEY_BANK, "{not json");
		assertFalse(client(prefs, "p1").service.bankSeen());
	}
}
