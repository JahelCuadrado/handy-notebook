package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Everything a player wrote for one world or server: its boards, in the order shown in the sidebar,
 * its corkboards of sticky notes (always one at least), and its places, in the order they were
 * added. Immutable: every change returns a new notebook (unchanged parts are shared). Changes
 * beyond {@link NotebookLimits} return this notebook unchanged; a bad index throws.
 */
public record Notebook(List<Board> boards, List<NoteBoard> noteBoards, List<Place> places) {
  private static final int NOT_FOUND = -1;

  public static final Notebook EMPTY = new Notebook(List.of(), List.of(), List.of());

  public Notebook {
    boards = List.copyOf(boards);
    noteBoards = noteBoards.isEmpty() ? List.of(NoteBoard.FIRST) : List.copyOf(noteBoards);
    places = List.copyOf(places);
  }

  /** A notebook without places. */
  public Notebook(List<Board> boards, List<NoteBoard> noteBoards) {
    this(boards, noteBoards, List.of());
  }

  public boolean canAddBoard() {
    return boards.size() < NotebookLimits.MAX_BOARDS;
  }

  public Notebook withBoardAdded(String title) {
    return withBoardAdded(title, List.of());
  }

  /**
   * Adds a board with these columns (empty, left to right; names cleaned, extra ones beyond the
   * column limit dropped), unless the notebook already has its most boards.
   */
  public Notebook withBoardAdded(String title, List<String> columnNames) {
    return withBoardAdded(title, "", columnNames);
  }

  /** The same, with an icon (an item id, empty for none). */
  public Notebook withBoardAdded(String title, String icon, List<String> columnNames) {
    if (!canAddBoard()) {
      return this;
    }
    Board board = new Board(title, icon, List.of());
    for (String column : columnNames) {
      board = board.withColumnAdded(column);
    }
    List<Board> next = new ArrayList<>(boards);
    next.add(board);
    return new Notebook(next, noteBoards, places);
  }

  public int cardCount() {
    int count = 0;
    for (Board board : boards) {
      count += board.cardCount();
    }
    return count;
  }

  /** Whether board {@code board} takes one more card: its own limit and the notebook's. */
  public boolean canAddCard(int board) {
    return boards.get(board).canAddCard() && cardCount() < NotebookLimits.MAX_CARDS_PER_NOTEBOOK;
  }

  /** Adds a card at the end of a column, unless the board or the notebook is full. */
  public Notebook withCardAdded(int board, int column, Card card) {
    if (!canAddCard(board)) {
      return this;
    }
    return withBoardReplaced(board, boards.get(board).withCardAdded(column, card));
  }

  /** Where a card sits: its board, its column and its index in that column. */
  public record CardPlace(int board, int column, int card) {}

  /**
   * Where this very card object is now (by identity, not by equal contents), or null when it is no
   * longer in the notebook. Lets a dialog opened on a card change that card even if others moved.
   */
  public @Nullable CardPlace find(Card card) {
    for (int board = 0; board < boards.size(); board++) {
      List<Column> columns = boards.get(board).columns();
      for (int column = 0; column < columns.size(); column++) {
        List<Card> cards = columns.get(column).cards();
        for (int index = 0; index < cards.size(); index++) {
          if (cards.get(index) == card) {
            return new CardPlace(board, column, index);
          }
        }
      }
    }
    return null;
  }

  public Notebook withCardReplaced(CardPlace place, Card card) {
    return withBoardReplaced(
        place.board(),
        boards.get(place.board()).withCardReplaced(place.column(), place.card(), card));
  }

  public Notebook withCardRemoved(CardPlace place) {
    return withBoardReplaced(
        place.board(), boards.get(place.board()).withCardRemoved(place.column(), place.card()));
  }

  public Notebook withBoardReplaced(int board, Board replacement) {
    List<Board> next = new ArrayList<>(boards);
    next.set(board, replacement);
    return new Notebook(next, noteBoards, places);
  }

  /**
   * The index of this very board (the same object, not an equal one), or -1 when it is gone or has
   * changed since: what an open dialog holds while other boards come and go.
   */
  public int indexOf(Board board) {
    for (int index = 0; index < boards.size(); index++) {
      if (boards.get(index) == board) {
        return index;
      }
    }
    return NOT_FOUND;
  }

  public Notebook withBoardRemoved(int board) {
    List<Board> next = new ArrayList<>(boards);
    next.remove(board);
    return new Notebook(next, noteBoards, places);
  }

  public boolean canAddNoteBoard() {
    return noteBoards.size() < NotebookLimits.MAX_NOTE_BOARDS;
  }

  /** Adds a corkboard at the end, unless the notebook already has its most or no room for it. */
  public Notebook withNoteBoardAdded(NoteBoard board) {
    if (!canAddNoteBoard()
        || noteCount() + board.notes().size() > NotebookLimits.MAX_NOTES_PER_NOTEBOOK) {
      return this;
    }
    List<NoteBoard> next = new ArrayList<>(noteBoards);
    next.add(board);
    return new Notebook(boards, next, places);
  }

  public Notebook withNoteBoardReplaced(int board, NoteBoard replacement) {
    List<NoteBoard> next = new ArrayList<>(noteBoards);
    next.set(board, replacement);
    return new Notebook(boards, next, places);
  }

  /** Removes a corkboard and its notes; the last one leaves an empty one in its place. */
  public Notebook withNoteBoardRemoved(int board) {
    List<NoteBoard> next = new ArrayList<>(noteBoards);
    next.remove(board);
    return new Notebook(boards, next, places);
  }

  /** The index of this very corkboard (see {@link #indexOf(Board)}), or -1. */
  public int indexOf(NoteBoard board) {
    for (int index = 0; index < noteBoards.size(); index++) {
      if (noteBoards.get(index) == board) {
        return index;
      }
    }
    return NOT_FOUND;
  }

  public int noteCount() {
    int count = 0;
    for (NoteBoard board : noteBoards) {
      count += board.notes().size();
    }
    return count;
  }

  /** Whether corkboard {@code board} takes one more note: its own limit and the notebook's. */
  public boolean canAddNote(int board) {
    return noteBoards.get(board).canAddNote()
        && noteCount() < NotebookLimits.MAX_NOTES_PER_NOTEBOOK;
  }

  /** Adds a note on top of a corkboard's others, unless it or the notebook is full. */
  public Notebook withNoteAdded(int board, StickyNote note) {
    return canAddNote(board)
        ? withNoteBoardReplaced(board, noteBoards.get(board).withNoteAdded(note))
        : this;
  }

  public boolean canAddPlace() {
    return places.size() < NotebookLimits.MAX_PLACES;
  }

  /**
   * Adds a place at the end of the list, unless the list is full. A place whose id is already taken
   * gets a new one, so a link never points at two places.
   */
  public Notebook withPlaceAdded(Place place) {
    if (!canAddPlace()) {
      return this;
    }
    List<Place> next = new ArrayList<>(places);
    next.add(placeIndex(place.id()) == NOT_FOUND ? place : place.withId(Place.newId()));
    return new Notebook(boards, noteBoards, next);
  }

  /** The place with this id, or null (no such place: deleted, or an empty id). */
  public @Nullable Place place(String id) {
    int index = placeIndex(id);
    return index == NOT_FOUND ? null : places.get(index);
  }

  /** The index of the place with this id, or -1. */
  public int placeIndex(String id) {
    if (id.isEmpty()) {
      return NOT_FOUND;
    }
    for (int index = 0; index < places.size(); index++) {
      if (places.get(index).id().equals(id)) {
        return index;
      }
    }
    return NOT_FOUND;
  }

  /** Replaces a place, keeping its id (the cards linked to it follow the change). */
  public Notebook withPlaceReplaced(int place, Place replacement) {
    List<Place> next = new ArrayList<>(places);
    next.set(place, replacement.withId(places.get(place).id()));
    return new Notebook(boards, noteBoards, next);
  }

  /**
   * Removes a place. Cards linked to it keep the (whitelisted, harmless) id, which no longer finds
   * a place, so they show none; simpler than rewriting every linked card. The card editor drops the
   * id the next time such a card is saved.
   */
  public Notebook withPlaceRemoved(int place) {
    List<Place> next = new ArrayList<>(places);
    next.remove(place);
    return new Notebook(boards, noteBoards, next);
  }
}
