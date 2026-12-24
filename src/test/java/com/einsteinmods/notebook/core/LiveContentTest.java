package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LiveContentTest {
  private static final Place HUB =
      new Place("hub", "Hub", 1, 70, 2, Place.NETHER, "minecraft:compass", Dye.RED);

  private static LiveCard card(String id) {
    return new LiveCard(id, new Card(id.toUpperCase(), "", false));
  }

  /** Two columns: "a" with cards 1, 2 and 3, and "b", empty. */
  private static LiveContent board() {
    return new LiveContent(
        "Base",
        List.of(
            new LiveColumn("a", "To do", List.of(card("1"), card("2"), card("3"))),
            new LiveColumn("b", "Done", List.of())),
        List.of());
  }

  private static LiveContent apply(LiveContent content, BoardChange change) {
    return assertInstanceOf(LiveContent.Outcome.Applied.class, content.apply(change)).content();
  }

  private static LiveRefusal refusal(LiveContent content, BoardChange change) {
    return assertInstanceOf(LiveContent.Outcome.Refused.class, content.apply(change)).why();
  }

  private static List<String> ids(LiveContent content, int column) {
    return content.columns().get(column).cards().stream().map(LiveCard::id).toList();
  }

  private static List<String> columnIds(LiveContent content) {
    return content.columns().stream().map(LiveColumn::id).toList();
  }

  @Test
  void aPrivateBoardKeepsItsCardsAndTakesOnlyItsLinkedPlaces() {
    Card linked = new Card("Farm", "text", true, Dye.LIME, "", List.of(), "hub");
    Card dangling = new Card("Old", "", false, null, "", List.of(), "gone");
    Board board = new Board("Base", List.of(new Column("To do", List.of(linked, dangling))));
    Place other = new Place("other", "Other", 0, 0, 0, Place.OVERWORLD, "", null);

    LiveContent live = LiveContent.of(board, List.of(other, HUB));

    assertEquals(List.of(HUB), live.places());
    assertEquals(linked, live.board().columns().getFirst().cards().getFirst());
    assertEquals("", live.board().columns().getFirst().cards().get(1).place());
  }

  @Test
  void movesNameTheItemToGoBefore() {
    LiveContent first = apply(board(), new BoardChange.MoveCard("3", "a", "1"));
    assertEquals(List.of("3", "1", "2"), ids(first, 0));
    LiveContent across = apply(first, new BoardChange.MoveCard("1", "b", ""));
    assertEquals(List.of("3", "2"), ids(across, 0));
    assertEquals(List.of("1"), ids(across, 1));
    LiveContent columns = apply(across, new BoardChange.MoveColumn("b", "a"));
    assertEquals(List.of("b", "a"), columnIds(columns));
    assertEquals(
        List.of("a", "b"), columnIds(apply(columns, new BoardChange.MoveColumn("b", "gone"))));
  }

  @Test
  void aMoveBeforeACardThatIsGoneGoesToTheEnd() {
    LiveContent content = apply(board(), new BoardChange.DeleteCard("2"));
    assertEquals(
        List.of("3", "1"), ids(apply(content, new BoardChange.MoveCard("1", "a", "2")), 0));
  }

  @Test
  void targetsThatAreGoneAreRefused() {
    LiveContent content = apply(board(), new BoardChange.DeleteColumn("a"));
    Card text = new Card("x", "", false);
    for (BoardChange change :
        List.of(
            new BoardChange.RenameColumn("a", "x"),
            new BoardChange.MoveColumn("a", ""),
            new BoardChange.DeleteColumn("a"),
            new BoardChange.AddCard("a", "9", text, null),
            new BoardChange.ReplaceCard("1", text, null),
            new BoardChange.MoveCard("1", "b", ""),
            new BoardChange.DeleteCard("1"))) {
      assertEquals(LiveRefusal.GONE, refusal(content, change), change.toString());
    }
    assertEquals(LiveRefusal.GONE, refusal(board(), new BoardChange.MoveCard("1", "z", "")));
  }

  @Test
  void ticksChangeOnlyTheirBox() {
    Card farm =
        new Card(
            "Farm",
            "text",
            false,
            Dye.LIME,
            "",
            List.of(new Subtask("Dig", false), new Subtask("Fill", false)),
            "");
    LiveContent content = apply(board(), new BoardChange.AddCard("b", "9", farm, null));
    // Two people at once: neither undoes the other's.
    content = apply(content, new BoardChange.TickSubtask("9", 0, "Dig", true));
    content = apply(content, new BoardChange.TickSubtask("9", 1, "Fill", true));
    content = apply(content, new BoardChange.TickCard("9", true));
    Card ticked = content.columns().get(1).cards().getFirst().card();
    assertEquals(farm.withDone(true).withSubtaskDone(0, true).withSubtaskDone(1, true), ticked);
    // Someone changed the subtasks meanwhile: the one ticked is not there any more.
    for (BoardChange gone :
        List.of(
            new BoardChange.TickSubtask("9", 0, "Fill", false),
            new BoardChange.TickSubtask("9", 2, "Dig", false),
            new BoardChange.TickSubtask("9", -1, "Dig", false),
            new BoardChange.TickSubtask("8", 0, "Dig", false),
            new BoardChange.TickCard("8", false))) {
      assertEquals(LiveRefusal.GONE, refusal(content, gone), gone.toString());
    }
  }

  @Test
  void idsAlreadyTakenAreRefused() {
    Card text = new Card("x", "", false);
    assertEquals(LiveRefusal.INVALID, refusal(board(), new BoardChange.AddColumn("a", "x")));
    assertEquals(LiveRefusal.INVALID, refusal(board(), new BoardChange.AddColumn("1", "x")));
    assertEquals(
        LiveRefusal.INVALID, refusal(board(), new BoardChange.AddCard("a", "b", text, null)));
  }

  @Test
  void aFullBoardTakesNoMore() {
    List<LiveCard> cards = new ArrayList<>();
    for (int index = 0; index < NotebookLimits.MAX_CARDS_PER_BOARD; index++) {
      cards.add(card("c" + index));
    }
    List<LiveColumn> columns = new ArrayList<>();
    for (int index = 0; index < NotebookLimits.MAX_COLUMNS_PER_BOARD; index++) {
      columns.add(new LiveColumn("k" + index, "", index == 0 ? cards : List.of()));
    }
    LiveContent full = new LiveContent("Full", columns, List.of());
    assertEquals(LiveRefusal.FULL, refusal(full, new BoardChange.AddColumn("new", "x")));
    assertEquals(
        LiveRefusal.FULL,
        refusal(full, new BoardChange.AddCard("k1", "new", new Card("x", "", false), null)));
  }

  @Test
  void aLinkedPlaceComesWithItsCardAndLeavesWithTheLastOne() {
    Card linked = new Card("Farm", "", false, null, "", List.of(), "hub");
    LiveContent one = apply(board(), new BoardChange.AddCard("b", "9", linked, HUB));
    assertEquals(List.of(HUB), one.places());
    Place renamed = new Place("hub", "Mine now", 9, 9, 9, Place.END, "", null);
    LiveContent two = apply(one, new BoardChange.AddCard("b", "8", linked, renamed));
    assertEquals(List.of(HUB), two.places(), "a card never changes another card's place");
    LiveContent left = apply(two, new BoardChange.DeleteCard("9"));
    assertEquals(List.of(HUB), left.places());
    Card unlinked = linked.withPlace("");
    assertEquals(List.of(), apply(left, new BoardChange.ReplaceCard("8", unlinked, null)).places());
    Card unknown = linked.withPlace("nowhere");
    LiveContent stripped = apply(board(), new BoardChange.AddCard("b", "9", unknown, HUB));
    assertEquals("", stripped.columns().get(1).cards().getFirst().card().place());
  }

  @Test
  void untouchedCardsStayTheSameObjects() {
    LiveContent content = board();
    LiveContent next = apply(content, new BoardChange.MoveCard("1", "b", ""));
    assertSame(
        content.columns().getFirst().cards().get(1).card(),
        next.board().columns().getFirst().cards().getFirst());
  }

  @Test
  void theOwnerGetsItBackWithoutDuplicatingPlaces() {
    Card linked = new Card("Farm", "", false, null, "", List.of(), "hub");
    Place own = new Place("hub", "My hub", 5, 5, 5, Place.NETHER, "", null);
    Place theirs = new Place("bea", "Bea's", 6, 6, 6, Place.OVERWORLD, "", null);
    LiveContent content = apply(board(), new BoardChange.AddCard("b", "9", linked, HUB));
    content = apply(content, new BoardChange.AddCard("b", "8", linked.withPlace("bea"), theirs));
    Notebook notebook = Notebook.EMPTY.withPlaceAdded(own).withBoardAdded("Other");

    Notebook next = content.addTo(notebook).orElseThrow();

    assertEquals(List.of(own, theirs), next.places());
    assertEquals(content.board(), next.boards().getLast());
    Notebook full = Notebook.EMPTY;
    for (int index = 0; index < NotebookLimits.MAX_BOARDS; index++) {
      full = full.withBoardAdded("b");
    }
    assertTrue(content.addTo(full).isEmpty());
  }

  @Test
  void whatItIsGivenToStaysWithTheCardUntilTheBoardIsNoLongerShared() {
    UUID bea = new UUID(1, 2);
    Card given =
        new Card(
            "Farm", "", false, null, "", List.of(new Subtask("Dig", false, bea)), "", List.of(bea));
    LiveContent content = apply(board(), new BoardChange.AddCard("b", "9", given, null));
    content = apply(content, new BoardChange.TickCard("9", true));
    content = apply(content, new BoardChange.TickSubtask("9", 0, "Dig", true));
    Card ticked = Objects.requireNonNull(content.card("9"));
    assertEquals(List.of(bea), ticked.people());
    assertEquals(new Subtask("Dig", true, bea), ticked.subtasks().getFirst());

    Notebook back = content.addTo(Notebook.EMPTY).orElseThrow();
    assertEquals(
        ticked.withoutPeople(), back.boards().getLast().columns().get(1).cards().getLast());
  }

  private static Place place(String id) {
    return new Place(id, id.toUpperCase(), 1, 2, 3, Place.OVERWORLD, "", null);
  }

  private static List<String> placeIds(LiveContent content) {
    return content.places().stream().map(Place::id).toList();
  }

  @Test
  void aListKeepsItsPlacesWithNoCardLinkingToThem() {
    LiveContent list = LiveContent.ofPlaces("Farms", "", List.of(place("a"), place("b")));
    list = apply(list, new BoardChange.AddPlaces(List.of(HUB)));
    assertEquals(List.of("a", "b", "hub"), placeIds(list));
    list = apply(list, new BoardChange.ReplacePlace(place("a").withId("hub")));
    assertEquals("A", list.places().getLast().name());
    list = apply(list, new BoardChange.DeletePlace("a"));
    list = apply(list, new BoardChange.RenameBoard("Bases", "minecraft:torch"));
    assertEquals(LiveKind.PLACES, list.kind());
    assertEquals(List.of("b", "hub"), placeIds(list));
    assertEquals(list, LiveJson.read(LiveJson.write(list)).orElseThrow());
  }

  @Test
  void aListRefusesWhatIsGoneRepeatedOrOverTheLimit() {
    LiveContent list = LiveContent.ofPlaces("Farms", "", List.of(place("a")));
    assertEquals(LiveRefusal.GONE, refusal(list, new BoardChange.ReplacePlace(HUB)));
    assertEquals(LiveRefusal.GONE, refusal(list, new BoardChange.DeletePlace("hub")));
    assertEquals(
        LiveRefusal.INVALID, refusal(list, new BoardChange.AddPlaces(List.of(place("a")))));
    List<Place> many = new ArrayList<>();
    for (int index = 0; index <= NotebookLimits.MAX_PLACES; index++) {
      many.add(place("p" + index));
    }
    LiveContent full = LiveContent.ofPlaces("Farms", "", many);
    assertEquals(NotebookLimits.MAX_PLACES, full.places().size());
    assertEquals(LiveRefusal.FULL, refusal(full, new BoardChange.AddPlaces(List.of(HUB))));
  }

  @Test
  void anAlbumKeepsItsPhotosInOrderUpToItsLimit() {
    UUID bea = new UUID(1, 2);
    LiveContent album = LiveContent.ofPhotos("Trip", "", List.of());
    for (int index = 0; index < NotebookLimits.MAX_PHOTOS_PER_ALBUM; index++) {
      album = apply(album, new BoardChange.AddPhoto(new LivePhoto("p" + index, bea, "Bea", index)));
    }
    LivePhoto more = new LivePhoto("more", bea, "Bea", 1);
    assertEquals(LiveRefusal.FULL, refusal(album, new BoardChange.AddPhoto(more)));
    album = apply(album, new BoardChange.DeletePhoto("p0"));
    assertEquals(LiveRefusal.GONE, refusal(album, new BoardChange.DeletePhoto("p0")));
    assertEquals(
        LiveRefusal.INVALID,
        refusal(album, new BoardChange.AddPhoto(new LivePhoto("p1", bea, "Bea", 1))));
    album = apply(album, new BoardChange.RenameBoard("Nether", "minecraft:torch"));
    assertEquals("p1", album.photos().getFirst().id());
    assertEquals(NotebookLimits.MAX_PHOTOS_PER_ALBUM - 1, album.photos().size());
    assertEquals(album, LiveJson.read(LiveJson.write(album)).orElseThrow());
    assertEquals(LiveRefusal.INVALID, refusal(album, new BoardChange.DeletePlace("p1")));
    assertEquals(LiveRefusal.INVALID, refusal(board(), new BoardChange.DeletePhoto("p1")));
    Notebook notebook = new Notebook(List.of(), List.of(), List.of(place("own")));
    assertEquals(notebook, album.addTo(notebook).orElseThrow(), "it leaves nothing behind");
  }

  @Test
  void boardsAndListsTakeOnlyTheirOwnChanges() {
    LiveContent list = LiveContent.ofPlaces("Farms", "", List.of(place("a")));
    assertEquals(LiveRefusal.INVALID, refusal(list, new BoardChange.DeleteCard("1")));
    for (BoardChange change :
        List.of(
            new BoardChange.AddPlaces(List.of(HUB)),
            new BoardChange.ReplacePlace(HUB),
            new BoardChange.DeletePlace("hub"))) {
      assertEquals(LiveRefusal.INVALID, refusal(board(), change));
    }
  }

  @Test
  void aListComesBackAsPlacesAndAddsNoBoard() {
    Notebook notebook = new Notebook(List.of(), List.of(), List.of(place("own"), place("a")));
    LiveContent list = LiveContent.ofPlaces("Farms", "", List.of(place("a"), place("b")));
    Notebook after = list.addTo(notebook).orElseThrow();
    assertEquals(List.of(), after.boards());
    assertEquals(List.of("own", "a", "b"), after.places().stream().map(Place::id).toList());
  }
}
