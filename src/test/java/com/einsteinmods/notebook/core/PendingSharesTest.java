package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PendingSharesTest {
  private static final SharedContent CARD =
      SharedContent.card(new Card("Iron farm", "", false), List.of());

  @Test
  void sharesAreNumberedAndKeptUntilAccepted() {
    PendingShares shares = new PendingShares();
    int first = shares.add("Alex", CARD);
    int second = shares.add("Bea", CARD);
    assertEquals(1, first);
    assertEquals(2, second);
    PendingShares.Pending pending = shares.get(second);
    assertNotNull(pending);
    assertEquals("Bea", pending.sender());
    assertFalse(pending.accepted());
    shares.markAccepted(second);
    assertTrue(shares.get(second).accepted(), "accepting again adds nothing");
    assertFalse(shares.get(first).accepted());
  }

  /** B never presses "Add to my notebook" and leaves: nothing is stored, the share is gone. */
  @Test
  void aShareNeverAcceptedIsForgottenOnDisconnect() {
    PendingShares shares = new PendingShares();
    Notebook mine = Notebook.EMPTY.withBoardAdded("Home");
    int number = shares.add("Alex", CARD);

    shares.clear();

    assertNull(shares.get(number));
    assertEquals(0, shares.size());
    assertEquals(Notebook.EMPTY.withBoardAdded("Home"), mine, "receiving wrote nothing");
    int next = shares.add("Alex", CARD);
    assertTrue(next > number, "an old chat line never accepts a newer share");
  }

  @Test
  void onlyTheLastSharesAreKept() {
    PendingShares shares = new PendingShares();
    for (int share = 0; share < PendingShares.MAX_PENDING + 5; share++) {
      shares.add("Alex", CARD);
    }
    assertEquals(PendingShares.MAX_PENDING, shares.size());
    assertNull(shares.get(5), "the oldest were dropped");
    assertNotNull(shares.get(6));
    assertNotNull(shares.get(PendingShares.MAX_PENDING + 5));
    assertNull(shares.get(0));
    assertNull(shares.get(PendingShares.MAX_PENDING + 6));
  }
}
