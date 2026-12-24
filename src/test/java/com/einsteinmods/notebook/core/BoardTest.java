package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class BoardTest {
  private static Card card(String title) {
    return new Card(title, "", false);
  }

  /** Columns "A" (a1, a2, a3) and "B" (b1). */
  private static Board sample() {
    return Board.named("Base")
        .withColumnAdded("A")
        .withColumnAdded("B")
        .withCardAdded(0, card("a1"))
        .withCardAdded(0, card("a2"))
        .withCardAdded(0, card("a3"))
        .withCardAdded(1, card("b1"));
  }

  private static List<String> titles(Board board, int column) {
    return board.columns().get(column).cards().stream().map(Card::title).toList();
  }

  @Test
  void addsColumnsAndCardsInOrder() {
    Board board = sample();
    assertEquals(List.of("A", "B"), board.columns().stream().map(Column::title).toList());
    assertEquals(List.of("a1", "a2", "a3"), titles(board, 0));
    assertEquals(4, board.cardCount());
  }

  @Test
  void movesACardToAnotherColumnAtTheGap() {
    Board moved = sample().withCardMoved(0, 1, 1, 0);
    assertEquals(List.of("a1", "a3"), titles(moved, 0));
    assertEquals(List.of("a2", "b1"), titles(moved, 1));
    Board atEnd = sample().withCardMoved(0, 0, 1, 1);
    assertEquals(List.of("b1", "a1"), titles(atEnd, 1));
  }

  @Test
  void movesACardIntoAnEmptyColumn() {
    Board board = sample().withColumnAdded("C").withCardMoved(1, 0, 2, 0);
    assertEquals(List.of(), titles(board, 1));
    assertEquals(List.of("b1"), titles(board, 2));
  }

  @Test
  void reordersWithinAColumnByGap() {
    assertEquals(List.of("a2", "a3", "a1"), titles(sample().withCardMoved(0, 0, 0, 3), 0));
    assertEquals(List.of("a3", "a1", "a2"), titles(sample().withCardMoved(0, 2, 0, 0), 0));
    assertEquals(List.of("a2", "a1", "a3"), titles(sample().withCardMoved(0, 0, 0, 2), 0));
  }

  @Test
  void droppingNextToItselfChangesNothing() {
    assertEquals(sample(), sample().withCardMoved(0, 1, 0, 1));
    assertEquals(sample(), sample().withCardMoved(0, 1, 0, 2));
    assertEquals(sample(), sample().withColumnMoved(0, 1));
  }

  @Test
  void movesColumnsWithTheirCards() {
    Board moved = sample().withColumnMoved(0, 2);
    assertEquals(List.of("B", "A"), moved.columns().stream().map(Column::title).toList());
    assertEquals(List.of("a1", "a2", "a3"), titles(moved, 1));
    assertEquals(sample(), moved.withColumnMoved(1, 0));
  }

  @Test
  void renamesReplacesAndDeletes() {
    Board board = sample().withColumnRenamed(1, "Done");
    assertEquals("Done", board.columns().get(1).title());
    assertEquals(List.of("b1"), titles(board, 1));
    Board edited = board.withCardReplaced(0, 1, new Card("new", "text", true));
    assertEquals(new Card("new", "text", true), edited.columns().get(0).cards().get(1));
    assertEquals(List.of("a1", "a3"), titles(edited.withCardRemoved(0, 1), 0));
    assertEquals(
        List.of("Done"),
        edited.withColumnRemoved(0).columns().stream().map(Column::title).toList());
  }

  @Test
  void badIndicesThrow() {
    assertThrows(IndexOutOfBoundsException.class, () -> sample().withCardMoved(0, 0, 1, 5));
    assertThrows(IndexOutOfBoundsException.class, () -> sample().withCardMoved(0, 0, 0, 4));
    assertThrows(IndexOutOfBoundsException.class, () -> sample().withColumnMoved(0, 3));
    assertThrows(IndexOutOfBoundsException.class, () -> sample().withCardRemoved(1, 1));
  }

  @Test
  void stopsAddingColumnsAtTheLimit() {
    Board board = Board.named("Full");
    for (int column = 0; column < NotebookLimits.MAX_COLUMNS_PER_BOARD; column++) {
      board = board.withColumnAdded("C" + column);
    }
    assertFalse(board.canAddColumn());
    assertSame(board, board.withColumnAdded("one more"));
  }

  @Test
  void stopsAddingCardsAtTheBoardLimitAcrossColumns() {
    Board board = Board.named("Full").withColumnAdded("A").withColumnAdded("B");
    for (int card = 0; card < NotebookLimits.MAX_CARDS_PER_BOARD; card++) {
      board = board.withCardAdded(card % 2, card("c" + card));
    }
    assertEquals(NotebookLimits.MAX_CARDS_PER_BOARD, board.cardCount());
    assertFalse(board.canAddCard());
    assertSame(board, board.withCardAdded(0, card("one more")));
    // Moving between columns is still allowed at the limit.
    assertTrue(board.withCardMoved(0, 0, 1, 0).columns().get(1).cards().size() > 250);
  }

  @Test
  void cardsAreCleanedWhenBuilt() {
    Card card = new Card("  line\nbreak  " + "x".repeat(100), "a\r\nb\rc\td  \n", true);
    assertEquals(NotebookLimits.MAX_TITLE_LENGTH, card.title().length());
    assertTrue(card.title().startsWith("line break  x"));
    assertEquals("a\nb\ncd", card.text());
    assertEquals(
        NotebookLimits.MAX_TEXT_LENGTH, new Card("t", "y".repeat(5000), false).text().length());
  }

  @Test
  void cuttingNeverSplitsASurrogatePair() {
    String emoji = "\uD83D\uDE00";
    String title = "x".repeat(NotebookLimits.MAX_TITLE_LENGTH - 1) + emoji;
    String cut = new Card(title, "", false).title();
    assertEquals(NotebookLimits.MAX_TITLE_LENGTH - 1, cut.length());
    assertFalse(Character.isHighSurrogate(cut.charAt(cut.length() - 1)));
  }

  @Test
  void sectionSignsAreDroppedSoNoFormattingApplies() {
    // Only the sign goes: the letter after it is the player's text, now plain.
    Card card = new Card("\u00A7cRed", "one \u00A7k\ntwo\u00A7", false);
    assertEquals("cRed", card.title());
    assertEquals("one k\ntwo", card.text());
    assertEquals("aBase", Board.named("\u00A7aBase").title());
  }
}
