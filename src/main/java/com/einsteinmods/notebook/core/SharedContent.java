package com.einsteinmods.notebook.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What one player shares with others: a card, a column, a board, a sticky note, a corkboard or a
 * place, as a small {@link Notebook} in the notebook file's own format ({@link NotebookJson}), so
 * it is read with the same whitelist and limits as a file: nothing received is trusted. A card, a
 * column or a board carries the places its cards link to (and no others).
 *
 * <p>Shapes: a card is the only card of the only column of the only board; a column the only column
 * of the only board; a board the only board; a note the only note of the only corkboard; a
 * corkboard the only one; a place the only place. Built only by the factories and {@link #decode},
 * so every instance has its kind's shape.
 */
public final class SharedContent {
  /** What is shared; {@link #ordinal} is its number on the wire (never reorder). */
  public enum Kind {
    CARD,
    COLUMN,
    BOARD,
    NOTE,
    PLACE,
    NOTE_BOARD;

    private static final Kind[] ALL = values();

    /** The kind numbered {@code index} on the wire, or null for a number no kind has. */
    public static @Nullable Kind fromIndex(int index) {
      return index >= 0 && index < ALL.length ? ALL[index] : null;
    }
  }

  /** Where the first received note goes, and how far each next one is moved (like a new note). */
  private static final int NOTE_OFFSET = 8;

  private static final int NOTE_STEP = 12;
  private static final int NOTE_STEPS = 8;
  private static final String NO_TITLE = "";
  private static final String NO_ICON = "";
  private static final String NO_PLACE = "";
  private static final char LINE_BREAK = '\n';

  private final Kind kind;
  private final Notebook content;

  private SharedContent(Kind kind, Notebook content) {
    this.kind = kind;
    this.content = content;
  }

  /** A card, with the place it links to when {@code places} has it. */
  public static SharedContent card(Card card, List<Place> places) {
    return of(
        Kind.CARD,
        new Board(NO_TITLE, List.of(new Column(NO_TITLE, List.of(card.withPin(null))))),
        places);
  }

  /** A column and its cards, with the places they link to. */
  public static SharedContent column(Column column, List<Place> places) {
    return of(Kind.COLUMN, new Board(NO_TITLE, List.of(unpinned(column))), places);
  }

  /** A board, with the places its cards link to. */
  public static SharedContent board(Board board, List<Place> places) {
    List<Column> columns = board.columns().stream().map(SharedContent::unpinned).toList();
    return of(Kind.BOARD, new Board(board.title(), board.icon(), columns), places);
  }

  /** What is pinned to a player's screen is theirs alone: sent or received, a share has no pins. */
  private static Column unpinned(Column column) {
    return new Column(
        column.title(), column.cards().stream().map(card -> card.withPin(null)).toList());
  }

  public static SharedContent note(StickyNote note) {
    return new SharedContent(
        Kind.NOTE, onCorkboard(new NoteBoard(NO_TITLE, NO_ICON, List.of(note.withPin(null)))));
  }

  /** A corkboard with all its notes. */
  public static SharedContent noteBoard(NoteBoard board) {
    List<StickyNote> notes = board.notes().stream().map(note -> note.withPin(null)).toList();
    return new SharedContent(
        Kind.NOTE_BOARD, onCorkboard(new NoteBoard(board.title(), board.icon(), notes)));
  }

  private static Notebook onCorkboard(NoteBoard board) {
    return new Notebook(List.of(), List.of(board), List.of());
  }

  public static SharedContent place(Place place) {
    return new SharedContent(Kind.PLACE, new Notebook(List.of(), List.of(), List.of(place)));
  }

  private static SharedContent of(Kind kind, Board board, List<Place> places) {
    Set<String> linked = new HashSet<>();
    for (Column column : board.columns()) {
      for (Card card : column.cards()) {
        if (!card.place().isEmpty()) {
          linked.add(card.place());
        }
      }
    }
    List<Place> carried = new ArrayList<>();
    for (Place place : places) {
      if (linked.remove(place.id())) {
        carried.add(place);
      }
    }
    return new SharedContent(kind, new Notebook(List.of(board), List.of(), carried));
  }

  public Kind kind() {
    return kind;
  }

  /** The shared items in their shape (see the class notes) and the places they carry. */
  public Notebook content() {
    return content;
  }

  /**
   * A one-line name for the chat: the card's, column's, board's or place's title, or a note's first
   * line with text, cleaned like a title.
   */
  public String title() {
    return switch (kind) {
      case CARD -> content.boards().getFirst().columns().getFirst().cards().getFirst().title();
      case COLUMN -> content.boards().getFirst().columns().getFirst().title();
      case BOARD -> content.boards().getFirst().title();
      case NOTE -> {
        String text = sharedNote().text().strip();
        int end = text.indexOf(LINE_BREAK);
        yield NotebookLimits.title(end < 0 ? text : text.substring(0, end));
      }
      case NOTE_BOARD -> content.noteBoards().getFirst().title();
      case PLACE -> content.places().getFirst().name();
    };
  }

  private StickyNote sharedNote() {
    return content.noteBoards().getFirst().notes().getFirst();
  }

  /** The cards it carries (a card, a column's or a board's; none for a note or a place). */
  public int cardCount() {
    return content.cardCount();
  }

  /** The compact JSON of {@link #content}, in UTF-8: what goes on the wire. */
  public byte[] encode() {
    return NotebookJson.writeCompact(content).getBytes(StandardCharsets.UTF_8);
  }

  /**
   * Reads content received from another player, as a notebook file is read (whitelist-first,
   * cleaned and clamped to {@link NotebookLimits}), then cut to its kind's shape: anything beyond
   * it (more boards, notes in a card share, places no card links to) is dropped.
   *
   * @param kindIndex the kind's number on the wire
   * @return empty when the kind is unknown, the bytes are over {@link
   *     NotebookLimits#MAX_SHARE_BYTES} (checked before decoding them), not UTF-8, not a notebook,
   *     or lack the item their kind needs
   */
  public static Optional<SharedContent> decode(int kindIndex, byte[] bytes) {
    Kind kind = Kind.fromIndex(kindIndex);
    if (kind == null || bytes.length > NotebookLimits.MAX_SHARE_BYTES) {
      return Optional.empty();
    }
    Notebook read;
    try {
      read = NotebookJson.parse(NotebookJson.utf8(bytes)).notebook();
    } catch (NotebookFormatException unreadable) {
      return Optional.empty();
    }
    List<Board> boards = read.boards();
    List<Place> places = read.places();
    return switch (kind) {
      case CARD -> {
        List<Column> columns = boards.isEmpty() ? List.of() : boards.getFirst().columns();
        List<Card> cards = columns.isEmpty() ? List.of() : columns.getFirst().cards();
        yield cards.isEmpty() ? Optional.empty() : Optional.of(card(cards.getFirst(), places));
      }
      case COLUMN -> {
        List<Column> columns = boards.isEmpty() ? List.of() : boards.getFirst().columns();
        yield columns.isEmpty()
            ? Optional.empty()
            : Optional.of(column(columns.getFirst(), places));
      }
      case BOARD ->
          boards.isEmpty() ? Optional.empty() : Optional.of(board(boards.getFirst(), places));
      case NOTE -> {
        List<StickyNote> notes = read.noteBoards().getFirst().notes();
        yield notes.isEmpty() ? Optional.empty() : Optional.of(note(notes.getFirst()));
      }
      case NOTE_BOARD -> {
        // A file without corkboards reads as one with a blank one: nothing was shared.
        NoteBoard shared = read.noteBoards().getFirst();
        yield shared.equals(NoteBoard.FIRST) ? Optional.empty() : Optional.of(noteBoard(shared));
      }
      case PLACE -> places.isEmpty() ? Optional.empty() : Optional.of(place(places.getFirst()));
    };
  }

  /**
   * {@code notebook} with this content added where the player keeps received things: a card at the
   * end of the column titled {@code receivedTitle} of board {@code board} (made when missing); a
   * column as a new last column of that board, under its own name; for both, a board titled {@code
   * receivedTitle} is made when there are none; a board as a new last board; a note on top of
   * corkboard {@code noteBoard}, near its top-left corner (like a new note); a corkboard as a new
   * last one; a place at the end of the places.
   *
   * <p>Every place added gets a new id, and the cards added link to the new ids in the same pass: a
   * received place never takes over a place the player already has, and a link to a place the share
   * did not carry is dropped. Nothing is added unless everything fits within {@link
   * NotebookLimits}.
   *
   * @param board the board the player has open (clamped to the boards there are)
   * @param noteBoard the corkboard the player has open (clamped to those there are)
   * @param receivedTitle the "Received" column's title in the player's language
   * @return empty when adding it all would pass a limit (then nothing is added)
   */
  public Optional<Notebook> addTo(
      Notebook notebook, int board, int noteBoard, String receivedTitle) {
    return switch (kind) {
      case CARD, COLUMN -> addCards(notebook, board, receivedTitle);
      case BOARD -> {
        Board shared = content.boards().getFirst();
        if (!notebook.canAddBoard()
            || notebook.cardCount() + shared.cardCount() > NotebookLimits.MAX_CARDS_PER_NOTEBOOK
            || !placesFit(notebook)) {
          yield Optional.empty();
        }
        Map<String, String> ids = newPlaceIds();
        List<Column> columns = new ArrayList<>(shared.columns().size());
        for (Column column : shared.columns()) {
          columns.add(new Column(column.title(), relinked(column.cards(), ids)));
        }
        List<Board> boards = new ArrayList<>(notebook.boards());
        boards.add(new Board(shared.title(), shared.icon(), columns));
        yield Optional.of(
            new Notebook(
                boards,
                notebook.noteBoards(),
                placesAdded(notebook.places(), ids),
                notebook.itemPins()));
      }
      case NOTE -> {
        int open = Math.clamp(noteBoard, 0, notebook.noteBoards().size() - 1);
        if (!notebook.canAddNote(open)) {
          yield Optional.empty();
        }
        int spot =
            NOTE_OFFSET + notebook.noteBoards().get(open).notes().size() % NOTE_STEPS * NOTE_STEP;
        yield Optional.of(notebook.withNoteAdded(open, sharedNote().at(spot, spot)));
      }
      case NOTE_BOARD -> {
        Notebook next = notebook.withNoteBoardAdded(content.noteBoards().getFirst());
        yield next == notebook ? Optional.empty() : Optional.of(next);
      }
      case PLACE ->
          notebook.canAddPlace()
              ? Optional.of(
                  notebook.withPlaceAdded(content.places().getFirst().withId(Place.newId())))
              : Optional.empty();
    };
  }

  private Optional<Notebook> addCards(Notebook notebook, int board, String receivedTitle) {
    Column shared = content.boards().getFirst().columns().getFirst();
    List<Card> received = shared.cards();
    if (notebook.cardCount() + received.size() > NotebookLimits.MAX_CARDS_PER_NOTEBOOK
        || !placesFit(notebook)) {
      return Optional.empty();
    }
    String title = NotebookLimits.title(receivedTitle);
    Notebook target = notebook;
    if (target.boards().isEmpty()) {
      if (!target.canAddBoard()) {
        return Optional.empty();
      }
      target = target.withBoardAdded(title);
    }
    int boardIndex = Math.clamp(board, 0, target.boards().size() - 1);
    Board open = target.boards().get(boardIndex);
    if (open.cardCount() + received.size() > NotebookLimits.MAX_CARDS_PER_BOARD) {
      return Optional.empty();
    }
    boolean ownColumn = kind == Kind.COLUMN;
    int column = ownColumn ? -1 : columnTitled(open, title);
    if (column < 0) {
      if (!open.canAddColumn()) {
        return Optional.empty();
      }
      open = open.withColumnAdded(ownColumn ? shared.title() : title);
      column = open.columns().size() - 1;
    }
    Map<String, String> ids = newPlaceIds();
    List<Card> cards = new ArrayList<>(open.columns().get(column).cards());
    cards.addAll(relinked(received, ids));
    List<Column> columns = new ArrayList<>(open.columns());
    columns.set(column, new Column(columns.get(column).title(), cards));
    Notebook next =
        target.withBoardReplaced(boardIndex, new Board(open.title(), open.icon(), columns));
    return Optional.of(
        new Notebook(
            next.boards(), next.noteBoards(), placesAdded(next.places(), ids), next.itemPins()));
  }

  private static int columnTitled(Board board, String title) {
    List<Column> columns = board.columns();
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).title().equals(title)) {
        return index;
      }
    }
    return -1;
  }

  private boolean placesFit(Notebook notebook) {
    return notebook.places().size() + content.places().size() <= NotebookLimits.MAX_PLACES;
  }

  /** A new id for every place carried, by its id in the share. */
  private Map<String, String> newPlaceIds() {
    Map<String, String> ids = new HashMap<>();
    for (Place place : content.places()) {
      ids.put(place.id(), Place.newId());
    }
    return ids;
  }

  /** {@code places} then the carried places under their new ids. */
  private List<Place> placesAdded(List<Place> places, Map<String, String> ids) {
    List<Place> next = new ArrayList<>(places.size() + ids.size());
    next.addAll(places);
    for (Place place : content.places()) {
      next.add(place.withId(ids.get(place.id())));
    }
    return next;
  }

  /** The cards linked to the new ids; a link to a place not carried is dropped. */
  private static List<Card> relinked(List<Card> cards, Map<String, String> ids) {
    List<Card> next = new ArrayList<>(cards.size());
    for (Card card : cards) {
      String place = ids.getOrDefault(card.place(), NO_PLACE);
      next.add(
          new Card(
              card.title(),
              card.text(),
              card.done(),
              card.color(),
              card.icon(),
              card.subtasks(),
              place));
    }
    return next;
  }
}
