package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ToldPointerTest {
  private static final Pointer HERE = new Pointer("todo", "one", false, 5, 6);
  private static final Pointer THERE = new Pointer("todo", "two", false, 5, 6);
  private static final long START = 10_000;

  private final ToldPointer mouse = new ToldPointer();

  @Test
  void nothingIsSentWhileNobodyLooks() {
    assertFalse(mouse.due(START));
    assertFalse(mouse.left());
    mouse.watched(true);
    assertTrue(mouse.due(START));
    assertTrue(mouse.moved(HERE, START));
    mouse.watched(false);
    assertFalse(mouse.due(START + ToldPointer.MILLIS));
    assertFalse(mouse.left());
  }

  @Test
  void itIsSentTenTimesPerSecondAtMostAndOnlyWhenItMoves() {
    mouse.watched(true);
    assertTrue(mouse.moved(HERE, START));
    assertFalse(mouse.due(START + ToldPointer.MILLIS - 1));
    assertTrue(mouse.due(START + ToldPointer.MILLIS));
    assertFalse(mouse.moved(HERE, START + ToldPointer.MILLIS));
    assertTrue(mouse.moved(THERE, START + 2 * ToldPointer.MILLIS));
  }

  @Test
  void whoeverBeginsToLookIsToldThoughItDidNotMove() {
    mouse.watched(true);
    mouse.moved(HERE, START);
    mouse.joined();
    assertTrue(mouse.moved(HERE, START + ToldPointer.MILLIS));
    assertFalse(mouse.moved(HERE, START + 2 * ToldPointer.MILLIS));
  }

  /** The others still see it where it was: a newcomer does not change what they know. */
  @Test
  void leavingRightAfterSomeoneBeginsToLookIsTold() {
    mouse.watched(true);
    mouse.moved(HERE, START);
    mouse.joined();
    assertTrue(mouse.left());
    assertFalse(mouse.left(), "once");

    mouse.moved(HERE, START);
    mouse.joined();
    assertTrue(mouse.moved(Pointer.AWAY, START + ToldPointer.MILLIS));
    assertEquals(Pointer.AWAY, mouse.told());
  }

  @Test
  void aNewcomerNeedsNoWordOfAMouseThatIsAway() {
    mouse.watched(true);
    mouse.joined();
    assertFalse(mouse.moved(Pointer.AWAY, START));
  }
}
