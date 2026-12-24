package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class SharedContentTest {
  private static final String RECEIVED = "Received";
  private static final Place BASE =
      new Place("base-id", "Base", 100, 64, -200, Place.OVERWORLD, "minecraft:red_bed", Dye.RED);
  private static final Place FARM = new Place("farm-id", "Farm", 5, 70, 5, Place.NETHER, "", null);
  private static final Place UNLINKED = new Place("other-id", "Other", 0, 0, 0, "", "", null);
  private static final List<Place> PLACES = List.of(BASE, FARM, UNLINKED);
  private static final Card LINKED =
      new Card(
          "Iron farm",
          "Needs 20 villagers\nand a zombie",
          false,
          Dye.ORANGE,
          "minecraft:iron_ingot",
          List.of(new Subtask("Find villagers", true), new Subtask("Build pods", false)),
          FARM.id());
  private static final Card PLAIN = new Card("Plain", "", true);
  private static final Card DANGLING =
      new Card("Lost link", "", false, null, "", List.of(), "gone-id");

  private static SharedContent roundTrip(SharedContent content) {
    return SharedContent.decode(content.kind().ordinal(), content.encode()).orElseThrow();
  }

  private static byte[] utf8(String json) {
    return json.getBytes(StandardCharsets.UTF_8);
  }

  private static int kind(SharedContent.Kind kind) {
    return kind.ordinal();
  }

  // ---------------------------------------------------------------------------------------------
  // The wire: round trips, shapes and what is refused.

  @Test
  void everyKindSurvivesTheTrip() {
    Column column = new Column("Farms", List.of(LINKED, PLAIN));
    Board board = new Board("Base", List.of(column, new Column("Done", List.of(DANGLING))));
    StickyNote note = new StickyNote("Buy\nsugar cane", Dye.LIME, 40, 80);
    List<SharedContent> shares =
        List.of(
            SharedContent.card(LINKED, PLACES),
            SharedContent.column(column, PLACES),
            SharedContent.board(board, PLACES),
            SharedContent.note(note),
            SharedContent.place(BASE));
    for (SharedContent share : shares) {
      SharedContent back = roundTrip(share);
      assertEquals(share.kind(), back.kind());
      assertEquals(share.content(), back.content(), share.kind().name());
      assertEquals(share.title(), back.title());
    }
  }

  @Test
  void aCardCarriesOnlyThePlaceItLinksTo() {
    assertEquals(List.of(FARM), SharedContent.card(LINKED, PLACES).content().places());
    assertEquals(List.of(), SharedContent.card(PLAIN, PLACES).content().places());
    assertEquals(List.of(), SharedContent.card(DANGLING, PLACES).content().places());
  }

  @Test
  void titlesNameWhatIsShared() {
    assertEquals("Iron farm", SharedContent.card(LINKED, PLACES).title());
    assertEquals("Farms", SharedContent.column(new Column("Farms", List.of()), PLACES).title());
    assertEquals("Base", SharedContent.board(Board.named("Base"), PLACES).title());
    assertEquals("Buy", SharedContent.note(new StickyNote("Buy\nsugar", Dye.YELLOW, 0, 0)).title());
    assertEquals(
        "Buy", SharedContent.note(new StickyNote("\n \nBuy\nsugar", Dye.YELLOW, 0, 0)).title());
    assertEquals("Base", SharedContent.place(BASE).title());
  }

  @Test
  void refusesContentOverTheLimitBeforeReadingIt() {
    byte[] big = new byte[NotebookLimits.MAX_SHARE_BYTES + 1];
    assertTrue(SharedContent.decode(kind(SharedContent.Kind.NOTE), big).isEmpty());
  }

  @Test
  void refusesMalformedContentWithoutThrowing() {
    int card = kind(SharedContent.Kind.CARD);
    assertTrue(SharedContent.decode(card, utf8("not json")).isEmpty());
    assertTrue(SharedContent.decode(card, utf8("[1, 2]")).isEmpty());
    assertTrue(SharedContent.decode(card, utf8("{\"boards\": []}")).isEmpty(), "no version");
    assertTrue(SharedContent.decode(card, new byte[] {'{', (byte) 0xC3, '}'}).isEmpty());
    assertTrue(SharedContent.decode(card, new byte[0]).isEmpty());
    byte[] valid = SharedContent.card(PLAIN, PLACES).encode();
    assertTrue(SharedContent.decode(-1, valid).isEmpty(), "unknown kind");
    assertTrue(SharedContent.decode(99, valid).isEmpty(), "unknown kind");
  }

  @Test
  void refusesAKindWithoutItsItem() {
    byte[] empty = utf8("{\"version\": 1}");
    for (SharedContent.Kind kind : SharedContent.Kind.values()) {
      assertTrue(SharedContent.decode(kind(kind), empty).isEmpty(), kind.name());
    }
    byte[] columnWithoutCards =
        utf8(
            "{\"version\": 1, \"boards\": [{\"title\": \"B\", \"columns\": [{\"title\": \"C\"}]}]}");
    assertTrue(SharedContent.decode(kind(SharedContent.Kind.CARD), columnWithoutCards).isEmpty());
    assertTrue(
        SharedContent.decode(kind(SharedContent.Kind.COLUMN), columnWithoutCards).isPresent());
  }

  @Test
  void ignoresExtraFieldsAndItemsBeyondTheShape() {
    String json =
        "{\"version\": 1, \"evil\": {\"x\": 1}, \"boards\": ["
            + "{\"title\": \"B\", \"columns\": [{\"title\": \"C\", \"cards\": ["
            + "{\"title\": \"First\", \"script\": \"rm -rf\", \"place\": \"p1\"},"
            + "{\"title\": \"Second\"}]}]},"
            + "{\"title\": \"Other board\"}],"
            + "\"notes\": [{\"text\": \"stowaway\"}],"
            + "\"places\": [{\"id\": \"p1\", \"name\": \"Linked\"}, {\"id\": \"p2\", \"name\": \"Not\"}]}";
    SharedContent card =
        SharedContent.decode(kind(SharedContent.Kind.CARD), utf8(json)).orElseThrow();
    Notebook content = card.content();
    assertEquals(1, content.boards().size());
    assertEquals(1, content.boards().getFirst().columns().size());
    assertEquals(
        List.of(new Card("First", "", false, null, "", List.of(), "p1")),
        content.boards().getFirst().columns().getFirst().cards());
    assertEquals(List.of(), content.noteBoards().getFirst().notes());
    assertEquals(List.of("p1"), content.places().stream().map(Place::id).toList());
  }

  @Test
  void clipsTooLongTextsAndCleansIds() {
    String longTitle = "T".repeat(500);
    String longText = "x".repeat(NotebookLimits.MAX_NOTE_TEXT_LENGTH * 3);
    String json =
        "{\"version\": 1, \"notes\": [{\"text\": \""
            + longText
            + "\", \"color\": \"not-a-dye\", \"x\": -50, \"y\": 1e12}],"
            + " \"places\": [{\"id\": \"BAD ID!\", \"name\": \""
            + longTitle
            + "\", \"x\": 1e300, \"dimension\": \"§evil\", \"icon\": \"../../etc\"}]}";
    StickyNote note =
        SharedContent.decode(kind(SharedContent.Kind.NOTE), utf8(json))
            .orElseThrow()
            .content()
            .noteBoards()
            .getFirst()
            .notes()
            .getFirst();
    assertEquals(NotebookLimits.MAX_NOTE_TEXT_LENGTH, note.text().length());
    assertEquals(StickyNote.DEFAULT_COLOR, note.color());
    assertEquals(0, note.x());
    assertEquals(NotebookLimits.MAX_NOTE_POSITION, note.y());
    Place place =
        SharedContent.decode(kind(SharedContent.Kind.PLACE), utf8(json))
            .orElseThrow()
            .content()
            .places()
            .getFirst();
    assertEquals(NotebookLimits.MAX_TITLE_LENGTH, place.name().length());
    assertEquals(NotebookLimits.MAX_COORDINATE, place.x());
    assertEquals(Place.OVERWORLD, place.dimension());
    assertEquals("", place.icon());
    assertEquals(place.id(), NotebookLimits.placeId(place.id()), "a valid new id");
  }

  @Test
  void aShareJustUnderTheLimitIsRead() {
    List<Card> cards = new ArrayList<>();
    for (int index = 0; index < 30; index++) {
      cards.add(new Card("Card " + index, "y".repeat(NotebookLimits.MAX_TEXT_LENGTH), false));
    }
    SharedContent column = SharedContent.column(new Column("Big", cards), PLACES);
    byte[] bytes = column.encode();
    assertTrue(bytes.length <= NotebookLimits.MAX_SHARE_BYTES, "fits: " + bytes.length);
    assertEquals(30, roundTrip(column).cardCount());
    List<Card> more = new ArrayList<>(cards);
    more.addAll(cards);
    byte[] tooBig = SharedContent.column(new Column("Too big", more), PLACES).encode();
    assertTrue(tooBig.length > NotebookLimits.MAX_SHARE_BYTES);
    assertTrue(SharedContent.decode(kind(SharedContent.Kind.COLUMN), tooBig).isEmpty());
  }

  // ---------------------------------------------------------------------------------------------
  // Accepting: destinations, new ids and limits.

  private static Notebook withBoards(String... titles) {
    Notebook notebook = Notebook.EMPTY;
    for (String title : titles) {
      notebook = notebook.withBoardAdded(title, List.of("To do"));
    }
    return notebook;
  }

  private static List<Card> receivedCards(Notebook notebook, int board) {
    for (Column column : notebook.boards().get(board).columns()) {
      if (column.title().equals(RECEIVED)) {
        return column.cards();
      }
    }
    throw new AssertionError("no Received column");
  }

  @Test
  void aCardGoesToTheReceivedColumnOfTheOpenBoardWithItsPlaceUnderANewId() {
    Notebook mine = withBoards("Home", "Trips").withPlaceAdded(FARM);
    SharedContent share = roundTrip(SharedContent.card(LINKED, PLACES));

    Notebook next = share.addTo(mine, 1, 0, RECEIVED).orElseThrow();

    assertEquals(List.of("To do"), titles(next.boards().get(0)), "other boards untouched");
    assertEquals(List.of("To do", RECEIVED), titles(next.boards().get(1)));
    Card added = receivedCards(next, 1).getFirst();
    assertEquals(LINKED.title(), added.title());
    assertEquals(LINKED.subtasks(), added.subtasks());
    assertNotEquals(FARM.id(), added.place(), "never takes over my own place's id");
    Place place = next.place(added.place());
    assertEquals(FARM.name(), place.name());
    assertEquals(FARM.dimension(), place.dimension());
    assertEquals(2, next.places().size());
    assertEquals(FARM, next.places().getFirst(), "my place stays as it was");

    Notebook twice = share.addTo(next, 1, 0, RECEIVED).orElseThrow();
    assertEquals(2, receivedCards(twice, 1).size(), "the same column takes the next one");
    assertEquals(List.of("To do", RECEIVED), titles(twice.boards().get(1)));
    assertNotEquals(receivedCards(twice, 1).get(0).place(), receivedCards(twice, 1).get(1).place());
  }

  @Test
  void aColumnsCardsKeepTheirOwnLinksAndDropDanglingOnes() {
    Column column = new Column("Shared", List.of(LINKED, PLAIN, DANGLING, LINKED));
    SharedContent share = roundTrip(SharedContent.column(column, PLACES));
    assertEquals(1, share.content().places().size(), "one place for both linked cards");

    Notebook next = share.addTo(withBoards("Home"), 0, 0, RECEIVED).orElseThrow();

    List<Card> cards = next.boards().getFirst().columns().getLast().cards();
    assertEquals(4, cards.size());
    assertEquals(1, next.places().size());
    String newId = next.places().getFirst().id();
    assertEquals(newId, cards.get(0).place());
    assertEquals("", cards.get(1).place());
    assertEquals("", cards.get(2).place(), "a link to a place not shared is dropped");
    assertEquals(newId, cards.get(3).place());
  }

  @Test
  void aColumnBecomesANewColumnOfTheOpenBoardWithItsName() {
    SharedContent share =
        roundTrip(SharedContent.column(new Column("To do", List.of(PLAIN)), PLACES));

    Notebook next = share.addTo(withBoards("Home", "Trips"), 1, 0, RECEIVED).orElseThrow();

    assertEquals(List.of("To do"), titles(next.boards().get(0)), "other boards untouched");
    Board open = next.boards().get(1);
    assertEquals(List.of("To do", "To do"), titles(open), "never merged into a namesake");
    assertEquals(List.of(), open.columns().get(0).cards());
    assertEquals(List.of(PLAIN), open.columns().get(1).cards());
  }

  @Test
  void withoutBoardsAColumnGoesToANewReceivedBoard() {
    Notebook next =
        SharedContent.column(new Column("Farms", List.of(PLAIN)), PLACES)
            .addTo(Notebook.EMPTY, 0, 0, RECEIVED)
            .orElseThrow();
    assertEquals(RECEIVED, next.boards().getFirst().title());
    assertEquals(List.of("Farms"), titles(next.boards().getFirst()));
  }

  @Test
  void withoutBoardsAReceivedBoardIsMade() {
    Notebook next =
        SharedContent.card(PLAIN, PLACES).addTo(Notebook.EMPTY, 0, 0, RECEIVED).orElseThrow();
    assertEquals(1, next.boards().size());
    assertEquals(RECEIVED, next.boards().getFirst().title());
    assertEquals(List.of(PLAIN), receivedCards(next, 0));
  }

  @Test
  void theOpenBoardIsClampedToTheBoardsThereAre() {
    Notebook next =
        SharedContent.card(PLAIN, PLACES).addTo(withBoards("A", "B"), 7, 0, RECEIVED).orElseThrow();
    assertEquals(List.of(PLAIN), receivedCards(next, 1));
  }

  @Test
  void aBoardBecomesANewBoard() {
    Board board =
        new Board("Base", List.of(new Column("Farms", List.of(LINKED)), Column.named("Done")));
    Notebook mine = withBoards("Home");
    Notebook next =
        roundTrip(SharedContent.board(board, PLACES)).addTo(mine, 0, 0, RECEIVED).orElseThrow();
    assertEquals(2, next.boards().size());
    Board added = next.boards().get(1);
    assertEquals("Base", added.title());
    assertEquals(List.of("Farms", "Done"), titles(added));
    String link = added.columns().getFirst().cards().getFirst().place();
    assertEquals(FARM.name(), next.place(link).name());
  }

  @Test
  void aNoteGoesOnTopOfTheCorkboard() {
    Notebook mine = Notebook.EMPTY.withNoteAdded(0, new StickyNote("Mine", Dye.YELLOW, 300, 300));
    StickyNote shared = new StickyNote("Theirs", Dye.BLUE, 3000, 3000);
    Notebook next = SharedContent.note(shared).addTo(mine, 0, 0, RECEIVED).orElseThrow();
    List<StickyNote> notes = next.noteBoards().getFirst().notes();
    assertEquals(2, notes.size());
    StickyNote added = notes.getLast();
    assertEquals("Theirs", added.text());
    assertEquals(Dye.BLUE, added.color());
    assertTrue(added.x() < 300 && added.y() < 300, "near the top-left, where it is seen");
  }

  @Test
  void aNoteGoesToTheCorkboardShown() {
    Notebook mine = Notebook.EMPTY.withNoteBoardAdded(new NoteBoard("Trips", "", List.of()));
    SharedContent note = SharedContent.note(new StickyNote("Theirs", Dye.BLUE, 0, 0));
    Notebook next = note.addTo(mine, 0, 1, RECEIVED).orElseThrow();
    assertEquals(0, next.noteBoards().get(0).notes().size());
    assertEquals(1, next.noteBoards().get(1).notes().size());
  }

  @Test
  void aCorkboardGoesWholeAsANewOne() {
    NoteBoard trips =
        new NoteBoard("Trips", "minecraft:map", List.of(new StickyNote("North", Dye.BLUE, 40, 50)));
    SharedContent share = roundTrip(SharedContent.noteBoard(trips));
    assertEquals("Trips", share.title());
    Notebook next = share.addTo(Notebook.EMPTY, 0, 0, RECEIVED).orElseThrow();
    assertEquals(List.of(NoteBoard.FIRST, trips), next.noteBoards());
    Notebook full = Notebook.EMPTY;
    while (full.canAddNoteBoard()) {
      full = full.withNoteBoardAdded(trips);
    }
    assertTrue(share.addTo(full, 0, 0, RECEIVED).isEmpty());
  }

  @Test
  void aPlaceGoesToCoordinatesUnderANewId() {
    Notebook mine = Notebook.EMPTY.withPlaceAdded(BASE);
    Notebook next = SharedContent.place(BASE).addTo(mine, 0, 0, RECEIVED).orElseThrow();
    assertEquals(2, next.places().size());
    assertNotEquals(BASE.id(), next.places().get(1).id());
    assertEquals(BASE.withId(next.places().get(1).id()), next.places().get(1));
  }

  @Test
  void nothingIsAddedWhenALimitWouldBePassed() {
    // A notebook with its most cards: 4 full boards.
    List<Card> full = Collections.nCopies(NotebookLimits.MAX_CARDS_PER_BOARD, PLAIN);
    List<Board> boards = new ArrayList<>();
    for (int board = 0; board < 4; board++) {
      boards.add(new Board("Full " + board, List.of(new Column("C", full))));
    }
    Notebook fullOfCards = new Notebook(boards, List.of(), List.of());
    assertTrue(SharedContent.card(PLAIN, PLACES).addTo(fullOfCards, 0, 0, RECEIVED).isEmpty());
    assertTrue(
        SharedContent.board(new Board("B", List.of(new Column("C", List.of(PLAIN)))), PLACES)
            .addTo(fullOfCards, 0, 0, RECEIVED)
            .isEmpty());

    Notebook fullBoard =
        new Notebook(List.of(new Board("Full", List.of(new Column("C", full)))), List.of());
    assertTrue(SharedContent.card(PLAIN, PLACES).addTo(fullBoard, 0, 0, RECEIVED).isEmpty());

    List<Place> places = new ArrayList<>();
    for (int index = 0; index < NotebookLimits.MAX_PLACES; index++) {
      places.add(new Place("", "P" + index, 0, 0, 0, "", "", null));
    }
    Notebook fullOfPlaces = new Notebook(List.of(Board.named("Home")), List.of(), places);
    assertTrue(SharedContent.place(BASE).addTo(fullOfPlaces, 0, 0, RECEIVED).isEmpty());
    assertTrue(
        SharedContent.card(LINKED, PLACES).addTo(fullOfPlaces, 0, 0, RECEIVED).isEmpty(),
        "its place would not fit: the card is not added either");
    assertTrue(SharedContent.card(PLAIN, PLACES).addTo(fullOfPlaces, 0, 0, RECEIVED).isPresent());

    List<StickyNote> notes =
        Collections.nCopies(NotebookLimits.MAX_NOTES, new StickyNote("n", Dye.YELLOW, 0, 0));
    Notebook fullOfNotes = new Notebook(List.of(), List.of(new NoteBoard("", "", notes)));
    assertTrue(
        SharedContent.note(new StickyNote("n", Dye.YELLOW, 0, 0))
            .addTo(fullOfNotes, 0, 0, RECEIVED)
            .isEmpty());

    List<Column> columns =
        Collections.nCopies(NotebookLimits.MAX_COLUMNS_PER_BOARD, Column.named("C"));
    Notebook fullOfColumns = new Notebook(List.of(new Board("Wide", columns)), List.of());
    assertTrue(SharedContent.card(PLAIN, PLACES).addTo(fullOfColumns, 0, 0, RECEIVED).isEmpty());
    assertTrue(
        SharedContent.column(Column.named("One more"), PLACES)
            .addTo(fullOfColumns, 0, 0, RECEIVED)
            .isEmpty());

    Notebook fullOfBoards = Notebook.EMPTY;
    for (int board = 0; board < NotebookLimits.MAX_BOARDS; board++) {
      fullOfBoards = fullOfBoards.withBoardAdded("B" + board);
    }
    assertTrue(
        SharedContent.board(Board.named("One more"), PLACES)
            .addTo(fullOfBoards, 0, 0, RECEIVED)
            .isEmpty());
  }

  private static List<String> titles(Board board) {
    return board.columns().stream().map(Column::title).toList();
  }
}
