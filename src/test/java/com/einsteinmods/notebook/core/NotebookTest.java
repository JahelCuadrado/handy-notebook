package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NotebookTest {
  private static List<String> titles(Notebook notebook) {
    return notebook.boards().stream().map(Board::title).toList();
  }

  @Test
  void addsRenamesReplacesAndRemovesBoards() {
    Notebook notebook = Notebook.EMPTY.withBoardAdded("Base").withBoardAdded("Farms");
    assertEquals(List.of("Base", "Farms"), titles(notebook));
    notebook = notebook.withBoardReplaced(1, Board.named("Mega farms"));
    assertEquals(List.of("Base", "Mega farms"), titles(notebook));
    Board withColumn = notebook.boards().get(0).withColumnAdded("Projects");
    notebook = notebook.withBoardReplaced(0, withColumn);
    assertEquals(withColumn, notebook.boards().get(0));
    assertEquals(List.of("Mega farms"), titles(notebook.withBoardRemoved(0)));
  }

  @Test
  void renamingKeepsTheColumns() {
    Board board = Board.named("Base").withColumnAdded("A").withLook("Home", "minecraft:torch");
    assertEquals("Home", board.title());
    assertEquals("minecraft:torch", board.icon());
    assertEquals(1, board.columns().size());
    assertEquals("minecraft:torch", board.withColumnAdded("B").icon(), "a change keeps the icon");
  }

  @Test
  void stopsAddingBoardsAtTheLimit() {
    Notebook notebook = Notebook.EMPTY;
    for (int board = 0; board < NotebookLimits.MAX_BOARDS; board++) {
      notebook = notebook.withBoardAdded("B" + board);
    }
    assertFalse(notebook.canAddBoard());
    assertSame(notebook, notebook.withBoardAdded("one more"));
  }

  @Test
  void stopsAddingCardsAtTheNotebookLimit() {
    Notebook notebook = Notebook.EMPTY;
    int fullBoards = NotebookLimits.MAX_CARDS_PER_NOTEBOOK / NotebookLimits.MAX_CARDS_PER_BOARD;
    for (int board = 0; board <= fullBoards; board++) {
      notebook =
          notebook
              .withBoardAdded("B" + board)
              .withBoardReplaced(board, Board.named("B" + board).withColumnAdded("C"));
    }
    Card card = new Card("c", "", false);
    for (int board = 0; board < fullBoards; board++) {
      for (int index = 0; index < NotebookLimits.MAX_CARDS_PER_BOARD; index++) {
        notebook = notebook.withCardAdded(board, 0, card);
      }
    }
    assertEquals(NotebookLimits.MAX_CARDS_PER_NOTEBOOK, notebook.cardCount());
    assertTrue(notebook.boards().get(fullBoards).canAddCard());
    assertFalse(notebook.canAddCard(fullBoards));
    assertSame(notebook, notebook.withCardAdded(fullBoards, 0, card));
  }

  @Test
  void addsACardWhileThereIsRoom() {
    Notebook notebook =
        Notebook.EMPTY
            .withBoardAdded("B")
            .withBoardReplaced(0, Board.named("B").withColumnAdded("C"));
    Card card = new Card("c", "", false);
    assertEquals(
        List.of(card), notebook.withCardAdded(0, 0, card).boards().get(0).columns().get(0).cards());
  }

  @Test
  void findsACardByIdentityAfterOthersMoved() {
    Card first = new Card("Same", "", false);
    Card second = new Card("Same", "", false);
    Board board =
        Board.named("B").withColumnAdded("A").withCardAdded(0, first).withCardAdded(0, second);
    Notebook notebook = Notebook.EMPTY.withBoardAdded("B").withBoardReplaced(0, board);
    assertEquals(new Notebook.CardPlace(0, 0, 1), notebook.find(second));
    Notebook moved =
        notebook.withBoardReplaced(0, notebook.boards().get(0).withCardMoved(0, 1, 0, 0));
    assertEquals(new Notebook.CardPlace(0, 0, 0), moved.find(second));
    assertEquals(new Notebook.CardPlace(0, 0, 1), moved.find(first));
    Card edited = new Card("Edited", "", true);
    Notebook saved = moved.withCardReplaced(moved.find(second), edited);
    assertEquals(List.of(edited, first), saved.boards().get(0).columns().get(0).cards());
    assertEquals(
        List.of(first),
        moved.withCardRemoved(moved.find(second)).boards().get(0).columns().get(0).cards());
    assertNull(Notebook.EMPTY.find(first));
  }

  @Test
  void aNewBoardCanStartWithColumns() {
    Notebook notebook = Notebook.EMPTY.withBoardAdded("Base", List.of("To do", "Doing", " Done\n"));
    Board board = notebook.boards().getFirst();
    assertEquals("Base", board.title());
    assertEquals(
        List.of("To do", "Doing", "Done"), board.columns().stream().map(Column::title).toList());
    assertEquals(0, board.cardCount());
  }

  @Test
  void defaultColumnsRespectTheLimits() {
    List<String> many = new ArrayList<>();
    for (int column = 0; column < NotebookLimits.MAX_COLUMNS_PER_BOARD + 3; column++) {
      many.add("C" + column);
    }
    Board board = Notebook.EMPTY.withBoardAdded("B", many).boards().getFirst();
    assertEquals(NotebookLimits.MAX_COLUMNS_PER_BOARD, board.columns().size());
    Notebook full = Notebook.EMPTY;
    for (int index = 0; index < NotebookLimits.MAX_BOARDS; index++) {
      full = full.withBoardAdded("B" + index);
    }
    assertEquals(full, full.withBoardAdded("One more", List.of("To do")));
  }

  @Test
  void aBoardIsFoundAsItselfWhateverComesAndGoes() {
    Notebook notebook =
        Notebook.EMPTY.withBoardAdded("A").withBoardAdded("Same").withBoardAdded("Same");
    Board last = notebook.boards().get(2);
    assertEquals(2, notebook.indexOf(last), "not the equal one before it");
    assertEquals(1, notebook.withBoardRemoved(0).indexOf(last));
    assertEquals(-1, notebook.withBoardRemoved(2).indexOf(last));
  }
}
