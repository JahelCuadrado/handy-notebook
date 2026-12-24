package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BoardLayoutTest {
  private static final int WIDTH = 100;
  private static final int GAP = 10;

  /** Column 0: cards 20, 30, 20 high (tops 0, 24, 58); column 1 empty; column 2 one card. */
  private static BoardLayout sample() {
    return BoardLayout.of(new int[][] {{20, 30, 20}, {}, {40}}, WIDTH, GAP, 4);
  }

  @Test
  void stacksColumnsAndCards() {
    BoardLayout layout = sample();
    assertEquals(3, layout.columnCount());
    assertEquals(220, layout.columnX(2));
    assertEquals(320, layout.contentWidth());
    assertEquals(58, layout.cardTop(0, 2));
    assertEquals(78, layout.columnContentHeight(0));
    assertEquals(0, layout.columnContentHeight(1));
    assertEquals(0, BoardLayout.of(new int[0][], WIDTH, GAP, 4).contentWidth());
  }

  @Test
  void findsColumnsAndGaps() {
    BoardLayout layout = sample();
    assertEquals(0, layout.columnAt(0));
    assertEquals(0, layout.columnAt(99));
    assertEquals(BoardLayout.NONE, layout.columnAt(105));
    assertEquals(1, layout.columnAt(110));
    assertEquals(BoardLayout.NONE, layout.columnAt(330));
    assertEquals(BoardLayout.NONE, layout.columnAt(-1));
    assertEquals(0, layout.columnGapAt(-50));
    assertEquals(0, layout.columnGapAt(49));
    assertEquals(1, layout.columnGapAt(50));
    assertEquals(2, layout.columnGapAt(200));
    assertEquals(3, layout.columnGapAt(5000));
  }

  @Test
  void findsCardsAndGaps() {
    BoardLayout layout = sample();
    assertEquals(0, layout.cardAt(0, 0));
    assertEquals(BoardLayout.NONE, layout.cardAt(0, 21));
    assertEquals(1, layout.cardAt(0, 24));
    assertEquals(2, layout.cardAt(0, 77));
    assertEquals(BoardLayout.NONE, layout.cardAt(0, 78));
    assertEquals(BoardLayout.NONE, layout.cardAt(1, 0));
    assertEquals(0, layout.cardGapAt(0, -10));
    assertEquals(0, layout.cardGapAt(0, 10));
    assertEquals(1, layout.cardGapAt(0, 11));
    assertEquals(2, layout.cardGapAt(0, 40));
    assertEquals(3, layout.cardGapAt(0, 500));
    assertEquals(0, layout.cardGapAt(1, 50));
  }

  @Test
  void findsTheFirstVisibleCard() {
    BoardLayout layout = sample();
    assertEquals(0, layout.firstCardEndingAfter(0, 0));
    assertEquals(1, layout.firstCardEndingAfter(0, 20));
    assertEquals(2, layout.firstCardEndingAfter(0, 54));
    assertEquals(3, layout.firstCardEndingAfter(0, 78));
  }

  @Test
  void clampsScrolling() {
    assertEquals(0, ScrollRange.clamp(-5, 100, 50));
    assertEquals(50, ScrollRange.clamp(80, 100, 50));
    assertEquals(0, ScrollRange.clamp(30, 40, 50));
  }
}
