package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Everything a player wrote for one world or server: its boards, in the order shown in the sidebar,
 * its corkboards of sticky notes (always one at least), and its places, in the order they were
 * added; and which places and shared things are pinned to the game screen. Immutable: every change
 * returns a new notebook (unchanged parts are shared). Changes beyond {@link NotebookLimits} return
 * this notebook unchanged; a bad index throws.
 */
public record Notebook(
    List<Board> boards, List<NoteBoard> noteBoards, List<Place> places, List<ItemPin> itemPins) {
  private static final int NOT_FOUND = -1;

  public static final Notebook EMPTY = new Notebook(List.of(), List.of(), List.of());

  public Notebook {
    boards = List.copyOf(boards);
    noteBoards = noteBoards.isEmpty() ? List.of(NoteBoard.FIRST) : List.copyOf(noteBoards);
    places = List.copyOf(places);
    itemPins = pinsThatStand(itemPins, places);
  }

  /** The first pin of each thing, at most {@link Pin#MAX}, without those of places now gone. */
  private static List<ItemPin> pinsThatStand(List<ItemPin> pins, List<Place> places) {
    if (pins.isEmpty()) {
      return List.of();
    }
    Set<ItemRef> known = new HashSet<>();
    List<ItemPin> kept = new ArrayList<>(pins.size());
    for (ItemPin each : pins) {
      ItemRef ref = each.ref();
      boolean stands =
          !ref.item().isEmpty()
              && (ref.live() || places.stream().anyMatch(place -> place.id().equals(ref.item())));
      if (stands && kept.size() < Pin.MAX && known.add(ref)) {
        kept.add(each);
      }
    }
    return List.copyOf(kept);
  }

  /** A notebook with nothing pinned but what its cards and notes say. */
  public Notebook(List<Board> boards, List<NoteBoard> noteBoards, List<Place> places) {
    this(boards, noteBoards, places, List.of());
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
    return new Notebook(next, noteBoards, places, itemPins);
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

  /**
   * What is pinned to the game screen, at most {@link Pin#MAX}: cards, then notes, in the
   * notebook's order, then places and shared things in the order they were pinned. Walks the whole
   * notebook: call it when the notebook changes, not per frame.
   */
  public List<Pinned> pinned() {
    List<Pinned> pinned = new ArrayList<>();
    for (Board board : boards) {
      for (Column column : board.columns()) {
        for (Card card : column.cards()) {
          Pin pin = card.pin();
          if (pin != null) {
            pinned.add(new Pinned.OfCard(card, pin));
          }
        }
      }
    }
    for (NoteBoard board : noteBoards) {
      for (StickyNote note : board.notes()) {
        Pin pin = note.pin();
        if (pin != null) {
          pinned.add(new Pinned.OfNote(note, pin));
        }
      }
    }
    for (ItemPin item : itemPins) {
      pinned.add(new Pinned.OfItem(item.ref(), item.pin()));
    }
    return pinned.size() <= Pin.MAX ? pinned : List.copyOf(pinned.subList(0, Pin.MAX));
  }

  /** Moves something pinned, or unpins it (null); this notebook if it is no longer there. */
  public Notebook withPin(Pinned pinned, @Nullable Pin pin) {
    return switch (pinned) {
      case Pinned.OfCard(Card card, Pin old) -> {
        CardPlace place = find(card);
        yield place == null ? this : withCardReplaced(place, card.withPin(pin));
      }
      case Pinned.OfNote(StickyNote note, Pin old) -> withNotePin(note, pin);
      case Pinned.OfItem(ItemRef ref, Pin old) ->
          itemPin(ref) == null ? this : withItemPin(ref, pin);
    };
  }

  /** Where a place or shared thing is pinned, or null. */
  public @Nullable Pin itemPin(ItemRef ref) {
    for (ItemPin each : itemPins) {
      if (each.ref().equals(ref)) {
        return each.pin();
      }
    }
    return null;
  }

  /** Pins a place or shared thing, moves its pin, or unpins it (null). */
  public Notebook withItemPin(ItemRef ref, @Nullable Pin pin) {
    List<ItemPin> next = new ArrayList<>(itemPins);
    int index = 0;
    while (index < next.size() && !next.get(index).ref().equals(ref)) {
      index++;
    }
    if (index == next.size()) {
      if (pin == null) {
        return this;
      }
      next.add(new ItemPin(ref, pin));
    } else if (pin == null) {
      next.remove(index);
    } else {
      next.set(index, new ItemPin(ref, pin));
    }
    return new Notebook(boards, noteBoards, places, next);
  }

  /** Unpins everything of a live board or list the player no longer has. */
  public Notebook withoutPinsOf(String board) {
    List<ItemPin> next =
        itemPins.stream().filter(each -> !each.ref().board().equals(board)).toList();
    return next.size() == itemPins.size() ? this : new Notebook(boards, noteBoards, places, next);
  }

  private Notebook withNotePin(StickyNote note, @Nullable Pin pin) {
    for (int board = 0; board < noteBoards.size(); board++) {
      List<StickyNote> notes = noteBoards.get(board).notes();
      for (int index = 0; index < notes.size(); index++) {
        if (notes.get(index) == note) {
          return withNoteBoardReplaced(
              board, noteBoards.get(board).withNoteReplaced(index, note.withPin(pin)));
        }
      }
    }
    return this;
  }

  public Notebook withBoardReplaced(int board, Board replacement) {
    List<Board> next = new ArrayList<>(boards);
    next.set(board, replacement);
    return new Notebook(next, noteBoards, places, itemPins);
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
    return new Notebook(next, noteBoards, places, itemPins);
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
    return new Notebook(boards, next, places, itemPins);
  }

  public Notebook withNoteBoardReplaced(int board, NoteBoard replacement) {
    List<NoteBoard> next = new ArrayList<>(noteBoards);
    next.set(board, replacement);
    return new Notebook(boards, next, places, itemPins);
  }

  /** Removes a corkboard and its notes; the last one leaves an empty one in its place. */
  public Notebook withNoteBoardRemoved(int board) {
    List<NoteBoard> next = new ArrayList<>(noteBoards);
    next.remove(board);
    return new Notebook(boards, next, places, itemPins);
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
    return new Notebook(boards, noteBoards, next, itemPins);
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
    return new Notebook(boards, noteBoards, next, itemPins);
  }

  /**
   * Removes a place. Cards linked to it keep the (whitelisted, harmless) id, which no longer finds
   * a place, so they show none; simpler than rewriting every linked card. The card editor drops the
   * id the next time such a card is saved.
   */
  public Notebook withPlaceRemoved(int place) {
    List<Place> next = new ArrayList<>(places);
    next.remove(place);
    return new Notebook(boards, noteBoards, next, itemPins);
  }
}
