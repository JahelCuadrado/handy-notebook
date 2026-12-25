package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * What is shared in real time. A board: its title and icon, its columns and cards under stable ids,
 * and the places its cards link to (they travel with the board, so everyone sees them). Immutable:
 * a change returns a new content sharing every part it did not touch, card objects included, so
 * what was laid out for them stays valid.
 *
 * <p>A list of places ({@link LiveKind#PLACES}) has no columns, and all its places are its own.
 *
 * <p>An album ({@link LiveKind#PHOTOS}) has only photos, in the order they were added.
 *
 * <p>Invariants kept by {@link #of}, {@link LiveJson} and {@link #apply}: ids are unique, the
 * limits of {@link NotebookLimits} hold, every card's place is carried, and a board only carries
 * linked places.
 */
public record LiveContent(
    LiveKind kind,
    String title,
    String icon,
    List<LiveColumn> columns,
    List<Place> places,
    List<LivePhoto> photos) {
  private static final String NO_PLACE = "";

  /** What {@link #apply} answers. */
  public sealed interface Outcome {
    record Applied(LiveContent content) implements Outcome {}

    record Refused(LiveRefusal why) implements Outcome {}
  }

  /** Where a card is: its column's index and its index there. */
  public record Spot(int column, int card) {}

  public LiveContent {
    title = NotebookLimits.title(title);
    icon = NotebookLimits.itemId(icon);
    columns = List.copyOf(columns);
    places = List.copyOf(places);
    photos = List.copyOf(photos);
  }

  /** A board. */
  public LiveContent(String title, String icon, List<LiveColumn> columns, List<Place> places) {
    this(LiveKind.BOARD, title, icon, columns, places, List.of());
  }

  /** A list of places: the first of each id, as many as fit. */
  public static LiveContent ofPlaces(String title, String icon, List<Place> places) {
    Set<String> known = new HashSet<>();
    List<Place> kept = new ArrayList<>();
    for (Place place : places) {
      if (kept.size() < NotebookLimits.MAX_PLACES && known.add(place.id())) {
        kept.add(place);
      }
    }
    return new LiveContent(LiveKind.PLACES, title, icon, List.of(), kept, List.of());
  }

  /** An album: the first of each id, as many as fit. */
  public static LiveContent ofPhotos(String title, String icon, List<LivePhoto> photos) {
    Set<String> known = new HashSet<>();
    List<LivePhoto> kept = new ArrayList<>();
    for (LivePhoto photo : photos) {
      if (kept.size() < NotebookLimits.MAX_PHOTOS_PER_ALBUM && known.add(photo.id())) {
        kept.add(photo);
      }
    }
    return new LiveContent(LiveKind.PHOTOS, title, icon, List.of(), List.of(), kept);
  }

  /** A content without an icon. */
  LiveContent(String title, List<LiveColumn> columns, List<Place> places) {
    this(title, "", columns, places);
  }

  /** A private board made live: new ids for its columns and cards, and the places they link to. */
  public static LiveContent of(Board board, List<Place> places) {
    List<LiveColumn> columns = new ArrayList<>(board.columns().size());
    for (Column column : board.columns()) {
      List<LiveCard> cards = new ArrayList<>(column.cards().size());
      for (Card card : column.cards()) {
        cards.add(new LiveCard(LiveIds.newId(), card));
      }
      columns.add(new LiveColumn(LiveIds.newId(), column.title(), cards));
    }
    return normalized(board.title(), board.icon(), columns, places);
  }

  /** The content with only the places its cards link to, and no link to a place it lacks. */
  static LiveContent normalized(
      String title, String icon, List<LiveColumn> columns, List<Place> places) {
    Set<String> linked = linked(columns);
    List<Place> carried = new ArrayList<>();
    Set<String> known = new HashSet<>();
    for (Place place : places) {
      if (linked.contains(place.id()) && known.add(place.id())) {
        carried.add(place);
      }
    }
    if (known.size() == linked.size()) {
      return new LiveContent(title, icon, columns, carried);
    }
    List<LiveColumn> next = new ArrayList<>(columns.size());
    for (LiveColumn column : columns) {
      List<LiveCard> cards = new ArrayList<>(column.cards().size());
      for (LiveCard card : column.cards()) {
        boolean dangling = !card.card().place().isEmpty() && !known.contains(card.card().place());
        cards.add(dangling ? new LiveCard(card.id(), card.card().withPlace(NO_PLACE)) : card);
      }
      next.add(new LiveColumn(column.id(), column.title(), cards));
    }
    return new LiveContent(title, icon, next, carried);
  }

  private static Set<String> linked(List<LiveColumn> columns) {
    Set<String> linked = new HashSet<>();
    for (LiveColumn column : columns) {
      for (LiveCard card : column.cards()) {
        if (!card.card().place().isEmpty()) {
          linked.add(card.card().place());
        }
      }
    }
    return linked;
  }

  /** The board as drawn: the same card objects, without ids. */
  public Board board() {
    return board(card -> card);
  }

  private Board board(UnaryOperator<Card> as) {
    List<Column> list = new ArrayList<>(columns.size());
    for (LiveColumn column : columns) {
      List<Card> cards = new ArrayList<>(column.cards().size());
      for (LiveCard card : column.cards()) {
        cards.add(as.apply(card.card()));
      }
      list.add(new Column(column.title(), cards));
    }
    return new Board(title, icon, list);
  }

  public int cardCount() {
    int count = 0;
    for (LiveColumn column : columns) {
      count += column.cards().size();
    }
    return count;
  }

  /** The index of the column with this id, or -1. */
  public int columnIndex(String id) {
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).id().equals(id)) {
        return index;
      }
    }
    return -1;
  }

  /** Where the card with this id is now, or null when it is gone. */
  public @Nullable Spot find(String id) {
    for (int column = 0; column < columns.size(); column++) {
      List<LiveCard> cards = columns.get(column).cards();
      for (int card = 0; card < cards.size(); card++) {
        if (cards.get(card).id().equals(id)) {
          return new Spot(column, card);
        }
      }
    }
    return null;
  }

  /** What someone who pinned {@code item} sees of it now, {@link Followed#GONE} without it. */
  public Followed followed(String item) {
    if (kind == LiveKind.PLACES) {
      Place place = place(item);
      return place == null ? Followed.GONE : new Followed(null, place);
    }
    Card card = card(item);
    return card == null ? Followed.GONE : new Followed(card, place(card.place()));
  }

  private @Nullable Place place(String id) {
    int index = placeIndex(id);
    return index < 0 ? null : places.get(index);
  }

  private int placeIndex(String id) {
    for (int index = 0; index < places.size(); index++) {
      if (places.get(index).id().equals(id)) {
        return index;
      }
    }
    return -1;
  }

  /** The index of the photo with this id, or -1. */
  public int photoIndex(String id) {
    for (int index = 0; index < photos.size(); index++) {
      if (photos.get(index).id().equals(id)) {
        return index;
      }
    }
    return -1;
  }

  private boolean taken(String id) {
    return id.isEmpty() || columnIndex(id) >= 0 || find(id) != null;
  }

  /**
   * Applies one change. A target that is gone, a limit reached or an id already taken is refused
   * and changes nothing. Depends only on this content and the change (no clock, no randomness).
   */
  public Outcome apply(BoardChange change) {
    LiveKind of =
        switch (change) {
          case BoardChange.RenameBoard any -> kind;
          case BoardChange.AddPlaces add -> LiveKind.PLACES;
          case BoardChange.ReplacePlace replace -> LiveKind.PLACES;
          case BoardChange.DeletePlace delete -> LiveKind.PLACES;
          case BoardChange.AddPhoto add -> LiveKind.PHOTOS;
          case BoardChange.DeletePhoto delete -> LiveKind.PHOTOS;
          default -> LiveKind.BOARD;
        };
    if (of != kind) {
      return refused(LiveRefusal.INVALID);
    }
    return switch (change) {
      case BoardChange.RenameBoard rename ->
          applied(new LiveContent(kind, rename.title(), rename.icon(), columns, places, photos));
      case BoardChange.AddColumn add -> {
        if (columns.size() >= NotebookLimits.MAX_COLUMNS_PER_BOARD) {
          yield refused(LiveRefusal.FULL);
        }
        if (taken(add.column())) {
          yield refused(LiveRefusal.INVALID);
        }
        List<LiveColumn> next = new ArrayList<>(columns);
        next.add(new LiveColumn(add.column(), add.title(), List.of()));
        yield applied(new LiveContent(title, icon, next, places));
      }
      case BoardChange.RenameColumn rename -> {
        int index = columnIndex(rename.column());
        yield index < 0
            ? refused(LiveRefusal.GONE)
            : applied(
                withColumn(
                    index,
                    new LiveColumn(rename.column(), rename.title(), columns.get(index).cards())));
      }
      case BoardChange.MoveColumn move -> {
        int index = columnIndex(move.column());
        if (index < 0) {
          yield refused(LiveRefusal.GONE);
        }
        List<LiveColumn> next = new ArrayList<>(columns);
        LiveColumn moved = next.remove(index);
        int before = new LiveContent(title, icon, next, places).columnIndex(move.before());
        next.add(before < 0 ? next.size() : before, moved);
        yield applied(new LiveContent(title, icon, next, places));
      }
      case BoardChange.DeleteColumn delete -> {
        int index = columnIndex(delete.column());
        if (index < 0) {
          yield refused(LiveRefusal.GONE);
        }
        List<LiveColumn> next = new ArrayList<>(columns);
        next.remove(index);
        yield applied(pruned(next, places));
      }
      case BoardChange.AddCard add -> addCard(add);
      case BoardChange.ReplaceCard replace -> {
        Spot spot = find(replace.card());
        if (spot == null) {
          yield refused(LiveRefusal.GONE);
        }
        List<Place> known = withPlace(replace.content(), replace.place());
        LiveCard next = new LiveCard(replace.card(), linkedOnlyTo(known, replace.content()));
        List<LiveCard> cards = new ArrayList<>(columns.get(spot.column()).cards());
        cards.set(spot.card(), next);
        yield applied(pruned(withCards(spot.column(), cards), known));
      }
      case BoardChange.TickCard tick -> {
        Card card = card(tick.card());
        yield card == null
            ? refused(LiveRefusal.GONE)
            : applied(withCard(tick.card(), card.withDone(tick.done())));
      }
      case BoardChange.TickSubtask tick -> {
        Card card = card(tick.card());
        yield card == null
                || tick.index() < 0
                || tick.index() >= card.subtasks().size()
                || !card.subtasks().get(tick.index()).text().equals(tick.text())
            ? refused(LiveRefusal.GONE)
            : applied(withCard(tick.card(), card.withSubtaskDone(tick.index(), tick.done())));
      }
      case BoardChange.MoveCard move -> moveCard(move);
      case BoardChange.DeleteCard delete -> {
        Spot spot = find(delete.card());
        if (spot == null) {
          yield refused(LiveRefusal.GONE);
        }
        List<LiveCard> cards = new ArrayList<>(columns.get(spot.column()).cards());
        cards.remove(spot.card());
        yield applied(pruned(withCards(spot.column(), cards), places));
      }
      case BoardChange.AddPlaces add -> {
        List<Place> next = new ArrayList<>(places);
        next.addAll(add.places());
        LiveContent list = ofPlaces(title, icon, next);
        if (list.places().size() == places.size()) {
          yield refused(
              places.size() >= NotebookLimits.MAX_PLACES ? LiveRefusal.FULL : LiveRefusal.INVALID);
        }
        yield applied(list);
      }
      case BoardChange.ReplacePlace replace -> {
        int index = placeIndex(replace.place().id());
        if (index < 0) {
          yield refused(LiveRefusal.GONE);
        }
        List<Place> next = new ArrayList<>(places);
        next.set(index, replace.place());
        yield applied(ofPlaces(title, icon, next));
      }
      case BoardChange.DeletePlace delete -> {
        int index = placeIndex(delete.place());
        if (index < 0) {
          yield refused(LiveRefusal.GONE);
        }
        List<Place> next = new ArrayList<>(places);
        next.remove(index);
        yield applied(ofPlaces(title, icon, next));
      }
      case BoardChange.AddPhoto add -> {
        if (photos.size() >= NotebookLimits.MAX_PHOTOS_PER_ALBUM) {
          yield refused(LiveRefusal.FULL);
        }
        if (photoIndex(add.photo().id()) >= 0) {
          yield refused(LiveRefusal.INVALID);
        }
        List<LivePhoto> next = new ArrayList<>(photos);
        next.add(add.photo());
        yield applied(ofPhotos(title, icon, next));
      }
      case BoardChange.DeletePhoto delete -> {
        int index = photoIndex(delete.photo());
        if (index < 0) {
          yield refused(LiveRefusal.GONE);
        }
        List<LivePhoto> next = new ArrayList<>(photos);
        next.remove(index);
        yield applied(ofPhotos(title, icon, next));
      }
    };
  }

  /** What the card with this id says now, or null when it is gone. */
  public @Nullable Card card(String id) {
    Spot spot = find(id);
    return spot == null ? null : columns.get(spot.column()).cards().get(spot.card()).card();
  }

  /** The content with what card {@code id} says replaced; its link is the same. */
  private LiveContent withCard(String id, Card next) {
    Spot spot = Objects.requireNonNull(find(id));
    List<LiveCard> cards = new ArrayList<>(columns.get(spot.column()).cards());
    cards.set(spot.card(), new LiveCard(id, next));
    return new LiveContent(title, icon, withCards(spot.column(), cards), places);
  }

  private Outcome addCard(BoardChange.AddCard add) {
    int column = columnIndex(add.column());
    if (column < 0) {
      return refused(LiveRefusal.GONE);
    }
    if (cardCount() >= NotebookLimits.MAX_CARDS_PER_BOARD) {
      return refused(LiveRefusal.FULL);
    }
    if (taken(add.card())) {
      return refused(LiveRefusal.INVALID);
    }
    List<Place> known = withPlace(add.content(), add.place());
    List<LiveCard> cards = new ArrayList<>(columns.get(column).cards());
    cards.add(new LiveCard(add.card(), linkedOnlyTo(known, add.content())));
    return applied(new LiveContent(title, icon, withCards(column, cards), known));
  }

  private Outcome moveCard(BoardChange.MoveCard move) {
    Spot spot = find(move.card());
    int target = columnIndex(move.column());
    if (spot == null || target < 0) {
      return refused(LiveRefusal.GONE);
    }
    List<LiveCard> source = new ArrayList<>(columns.get(spot.column()).cards());
    LiveCard card = source.remove(spot.card());
    List<LiveColumn> next = withCards(spot.column(), source);
    List<LiveCard> cards = new ArrayList<>(next.get(target).cards());
    int before = cards.size();
    for (int index = 0; index < cards.size(); index++) {
      if (cards.get(index).id().equals(move.before())) {
        before = index;
        break;
      }
    }
    cards.add(before, card);
    LiveColumn old = next.get(target);
    next.set(target, new LiveColumn(old.id(), old.title(), cards));
    return applied(new LiveContent(title, icon, next, places));
  }

  /**
   * The places with the one {@code card} links to added when the board lacks it. A place the board
   * already has stays as it is: a change to one card never alters another card's place.
   */
  private List<Place> withPlace(Card card, @Nullable Place carried) {
    if (carried == null || !carried.id().equals(card.place()) || place(carried.id()) != null) {
      return places;
    }
    List<Place> next = new ArrayList<>(places);
    next.add(carried);
    return next;
  }

  /** {@code card}, without its link when no known place has that id. */
  private static Card linkedOnlyTo(List<Place> known, Card card) {
    if (card.place().isEmpty()) {
      return card;
    }
    for (Place place : known) {
      if (place.id().equals(card.place())) {
        return card;
      }
    }
    return card.withPlace(NO_PLACE);
  }

  /** The content without the places no card links to any more. */
  private LiveContent pruned(List<LiveColumn> next, List<Place> known) {
    if (known.isEmpty()) {
      return new LiveContent(title, icon, next, known);
    }
    Set<String> linked = linked(next);
    List<Place> kept = new ArrayList<>(known);
    kept.removeIf(place -> !linked.contains(place.id()));
    return new LiveContent(title, icon, next, kept);
  }

  private LiveContent withColumn(int index, LiveColumn replacement) {
    List<LiveColumn> next = new ArrayList<>(columns);
    next.set(index, replacement);
    return new LiveContent(title, icon, next, places);
  }

  private List<LiveColumn> withCards(int column, List<LiveCard> cards) {
    List<LiveColumn> next = new ArrayList<>(columns);
    LiveColumn old = columns.get(column);
    next.set(column, new LiveColumn(old.id(), old.title(), cards));
    return next;
  }

  private static Outcome applied(LiveContent content) {
    return new Outcome.Applied(content);
  }

  private static Outcome refused(LiveRefusal why) {
    return new Outcome.Refused(why);
  }

  /**
   * {@code notebook} with this board added as a new last board: how its owner gets it back when
   * they stop sharing; a list of places joins the notebook's own, and an album leaves nothing. A
   * place the notebook still has (the owner's own, by id) is not added again and stays as the owner
   * has it; the others are added. Its cards are given to nobody any more.
   *
   * @return empty when the notebook has no room for all of it (then nothing is added)
   */
  public Optional<Notebook> addTo(Notebook notebook) {
    if (kind == LiveKind.PHOTOS) {
      return Optional.of(notebook);
    }
    List<Place> allPlaces = new ArrayList<>(notebook.places());
    for (Place place : places) {
      if (notebook.placeIndex(place.id()) < 0) {
        allPlaces.add(place);
      }
    }
    if (kind == LiveKind.PLACES) {
      return allPlaces.size() > NotebookLimits.MAX_PLACES
          ? Optional.empty()
          : Optional.of(
              new Notebook(
                  notebook.boards(), notebook.noteBoards(), allPlaces, notebook.itemPins()));
    }
    if (!notebook.canAddBoard()
        || notebook.cardCount() + cardCount() > NotebookLimits.MAX_CARDS_PER_NOTEBOOK
        || allPlaces.size() > NotebookLimits.MAX_PLACES) {
      return Optional.empty();
    }
    List<Board> boards = new ArrayList<>(notebook.boards());
    boards.add(board(Card::withoutPeople));
    return Optional.of(new Notebook(boards, notebook.noteBoards(), allPlaces, notebook.itemPins()));
  }
}
