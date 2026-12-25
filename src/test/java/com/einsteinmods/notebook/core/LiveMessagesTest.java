package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class LiveMessagesTest {
  private static final UUID BEA = new UUID(1, 2);
  private static final Place HUB =
      new Place("hub", "Hub", 1, 70, 2, Place.NETHER, "minecraft:compass", Dye.RED);
  private static final Card CARD =
      new Card(
          "Farm",
          "a\nb",
          true,
          Dye.LIME,
          "minecraft:stone",
          List.of(new Subtask("x", true, BEA), new Subtask("y", false)),
          "hub",
          List.of(new UUID(3, 4), BEA));

  private static final List<BoardChange> CHANGES =
      List.of(
          new BoardChange.RenameBoard("New", "minecraft:beacon"),
          new BoardChange.TickCard("c", true),
          new BoardChange.TickSubtask("c", 3, "Dig", false),
          new BoardChange.AddColumn("k", "Column"),
          new BoardChange.RenameColumn("k", "Column"),
          new BoardChange.MoveColumn("k", "j"),
          new BoardChange.DeleteColumn("k"),
          new BoardChange.AddCard("k", "c", CARD, HUB),
          new BoardChange.ReplaceCard("c", CARD, null),
          new BoardChange.MoveCard("c", "k", ""),
          new BoardChange.DeleteCard("c"),
          new BoardChange.AddPlaces(List.of(HUB)),
          new BoardChange.ReplacePlace(HUB),
          new BoardChange.DeletePlace("hub"),
          new BoardChange.AddPhoto(new LivePhoto("f", BEA, "Bea", 1_798_000_000_000L)),
          new BoardChange.DeletePhoto("f"));

  private static final int MEASURED_RUNS = 2000;
  private static final int MEASURED_WRITES = 100;

  private static byte[] utf8(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }

  @Test
  void everyRequestSurvivesTheWire() {
    LiveRequest.Guest guest = new LiveRequest.Guest(BEA, LiveRole.EDIT);
    List<LiveRequest> requests =
        new ArrayList<>(
            List.of(
                new LiveRequest.Hello(),
                new LiveRequest.View("b"),
                new LiveRequest.Unview(),
                new LiveRequest.Follow(List.of(new ItemRef("b", "c"), new ItemRef("p", "hub"))),
                new LiveRequest.Point(new Pointer("k", "c", false, 12, 34)),
                new LiveRequest.Point(new Pointer("k", "", true, 0, 3)),
                new LiveRequest.Point(Pointer.AWAY),
                new LiveRequest.Edit("b", "c"),
                new LiveRequest.EndEdit("b", "c"),
                new LiveRequest.Create(3, List.of(guest)),
                new LiveRequest.Create(4, List.of(guest), LiveKind.PLACES),
                new LiveRequest.AddPhoto("b", 5, 1_798_000_000_000L),
                new LiveRequest.GetPhoto("b", "f"),
                new LiveRequest.AskMembers("b"),
                new LiveRequest.SetGuest("b", guest),
                new LiveRequest.Remove("b", BEA),
                new LiveRequest.Accept("b"),
                new LiveRequest.Leave("b"),
                new LiveRequest.Stop("b"),
                new LiveRequest.StopDone("b"),
                new LiveRequest.StopFailed("b")));
    for (BoardChange change : CHANGES) {
      requests.add(new LiveRequest.Change("b", 7, change));
    }
    for (LiveRequest request : requests) {
      assertEquals(Optional.of(request), LiveMessages.readRequest(LiveMessages.write(request)));
    }
    assertEquals(kinds(LiveRequest.class), classes(requests), "every kind of request is covered");
    assertEquals(kinds(BoardChange.class), classes(CHANGES), "every kind of change is covered");
  }

  @Test
  void everyUpdateSurvivesTheWire() {
    LiveUpdate.Entry entry =
        new LiveUpdate.Entry("b", "Base", "minecraft:torch", BEA, "Bea", LiveRole.OWNER);
    List<LiveUpdate> updates =
        List.of(
            new LiveUpdate.Boards(List.of(entry)),
            new LiveUpdate.Listed(entry),
            new LiveUpdate.Listed(
                new LiveUpdate.Entry("p", "Farms", "", BEA, "Bea", LiveRole.EDIT, LiveKind.PLACES)),
            new LiveUpdate.Unlisted("p", LiveUpdate.Reason.LEFT, "Farms", "Bea", LiveKind.PLACES),
            new LiveUpdate.Invited("p", "Farms", BEA, "Bea", LiveRole.EDIT, LiveKind.PLACES),
            new LiveUpdate.Unlisted("b", LiveUpdate.Reason.STOPPED, "Base", "Bea"),
            new LiveUpdate.Snapshot("b", 1L << 40, Map.of("c", "Bea")),
            new LiveUpdate.Changed("b", 9, CHANGES.getFirst()),
            new LiveUpdate.Applied("b", 9, 7),
            new LiveUpdate.Refused("b", 7, LiveRefusal.LOCKED, "Bea"),
            new LiveUpdate.EditGranted("b", "c"),
            new LiveUpdate.Editor("b", "c", "Bea"),
            new LiveUpdate.Created(3, "b"),
            new LiveUpdate.PhotoAdded("b", 5, "Trip", BEA, "Bea"),
            new LiveUpdate.PhotoData("b", "f"),
            new LiveUpdate.Following(),
            new LiveUpdate.Item(new ItemRef("b", "c"), new Followed(CARD, HUB)),
            new LiveUpdate.Item(new ItemRef("p", "hub"), new Followed(null, HUB)),
            new LiveUpdate.Item(new ItemRef("b", "c"), Followed.GONE),
            new LiveUpdate.Invited("b", "Base", BEA, "Bea", LiveRole.VIEW),
            new LiveUpdate.Members(
                "b",
                List.of(
                    new LiveUpdate.Member(BEA, "Bea", LiveRole.EDIT, false),
                    new LiveUpdate.Member(new UUID(3, 4), "Carl", LiveRole.VIEW, true))),
            new LiveUpdate.Faces(
                "b",
                List.of(
                    new LiveUpdate.Face(BEA, "Bea", true),
                    new LiveUpdate.Face(new UUID(3, 4), "Carl", false))),
            new LiveUpdate.Looking("b", BEA, true),
            new LiveUpdate.Looking("b", BEA, false),
            new LiveUpdate.Pointed("b", BEA, new Pointer("k", "c", false, 12, 34)),
            new LiveUpdate.Pointed("b", BEA, Pointer.AWAY),
            new LiveUpdate.Assigned("b", "Base", "Farm", BEA, "Bea"),
            new LiveUpdate.Final("b"));
    for (LiveUpdate update : updates) {
      assertEquals(Optional.of(update), LiveMessages.readUpdate(LiveMessages.write(update)));
    }
    assertEquals(kinds(LiveUpdate.class), classes(updates), "every kind of update is covered");
  }

  private static Set<Class<?>> kinds(Class<?> type) {
    return Set.of(type.getPermittedSubclasses());
  }

  private static Set<Class<?>> classes(List<?> items) {
    Set<Class<?>> classes = new HashSet<>();
    items.forEach(item -> classes.add(item.getClass()));
    return classes;
  }

  @Test
  void whatDoesNotReadIsEmptyAndNeverThrows() {
    for (String bad :
        List.of(
            "",
            "{",
            "[]",
            "{}",
            "{\"t\":\"from_the_future\"}",
            "{\"t\":\"change\",\"board\":\"b\",\"change\":{\"t\":\"paint\"}}",
            "{\"t\":\"change\",\"board\":\"b\",\"change\":{\"t\":\"add_card\",\"column\":\"k\"}}",
            "{\"t\":\"change\",\"board\":\"b\",\"change\":{\"t\":\"delete_card\",\"card\":\"../x\"}}",
            "{\"t\":\"remove\",\"board\":\"b\",\"player\":\"me\"}")) {
      assertEquals(Optional.empty(), LiveMessages.readRequest(utf8(bad)), bad);
    }
    assertTrue(LiveMessages.readUpdate(new byte[] {(byte) 0xC0, 0x20}).isEmpty());
    assertTrue(
        LiveMessages.readRequest(new byte[NotebookLimits.MAX_LIVE_MESSAGE_BYTES + 1]).isEmpty());
  }

  @Test
  void aMouseIsKeptWithinReasonAndSmall() {
    String wild = "{\"t\":\"point\",\"column\":\"k\",\"card\":\"../x\",\"x\":1e9,\"y\":-5}";
    assertEquals(
        Optional.of(new LiveRequest.Point(new Pointer("k", "", false, Pointer.MAX_OFFSET, 0))),
        LiveMessages.readRequest(utf8(wild)));
    Pointer pointer = new Pointer(LiveIds.newId(), LiveIds.newId(), false, 100, 100);
    int up = LiveMessages.write(new LiveRequest.Point(pointer)).length;
    int down = LiveMessages.write(new LiveUpdate.Pointed(LiveIds.newId(), BEA, pointer)).length;
    System.out.printf(
        "[notebook-measure] a mouse moved: %d bytes up, %d to each other%n", up, down);
    assertTrue(down < 200, "was " + down);
  }

  @Test
  void aBoardsIconIsCheckedOnArrival() {
    BoardChange change = new BoardChange.RenameBoard("New", "Not an <item>");
    assertEquals(
        Optional.of(new LiveRequest.Change("b", 1, new BoardChange.RenameBoard("New", ""))),
        LiveMessages.readRequest(LiveMessages.write(new LiveRequest.Change("b", 1, change))));
  }

  @Test
  void aGuestCanNeverAskToBeAnOwner() {
    String json =
        "{\"t\":\"set_guest\",\"board\":\"b\",\"player\":\"" + BEA + "\",\"role\":\"owner\"}";
    assertEquals(
        Optional.of(new LiveRequest.SetGuest("b", new LiveRequest.Guest(BEA, LiveRole.VIEW))),
        LiveMessages.readRequest(utf8(json)));
  }

  /** The longest card there can be, with characters JSON writes as six bytes, fits a message. */
  @Test
  void theBiggestCardFitsAMessage() {
    String wide = "\u2028";
    Card biggest =
        new Card(
            wide.repeat(NotebookLimits.MAX_TITLE_LENGTH - 2) + "x",
            wide.repeat(NotebookLimits.MAX_TEXT_LENGTH - 1) + "x",
            false,
            Dye.LIGHT_BLUE,
            "minecraft:" + "a".repeat(100),
            Collections.nCopies(
                NotebookLimits.MAX_SUBTASKS,
                new Subtask(
                    "x" + wide.repeat(NotebookLimits.MAX_SUBTASK_LENGTH - 2) + "x", false, BEA)),
            "hub",
            people(NotebookLimits.MAX_CARD_PEOPLE + 1));
    assertEquals(NotebookLimits.MAX_CARD_PEOPLE, biggest.people().size());
    assertEquals(NotebookLimits.MAX_SUBTASKS, biggest.subtasks().size());
    assertEquals(NotebookLimits.MAX_TEXT_LENGTH, biggest.text().length());
    Place place =
        new Place(
            "hub",
            "x" + wide.repeat(NotebookLimits.MAX_TITLE_LENGTH - 2) + "x",
            -30_000_000,
            -30_000_000,
            -30_000_000,
            "minecraft:" + "a".repeat(100),
            "minecraft:" + "a".repeat(100),
            Dye.LIGHT_BLUE);
    BoardChange change = new BoardChange.AddCard(LiveIds.newId(), LiveIds.newId(), biggest, place);

    byte[] sent = LiveMessages.write(new LiveRequest.Change(LiveIds.newId(), 1 << 30, change));
    byte[] passedOn = LiveMessages.write(new LiveUpdate.Changed(LiveIds.newId(), 1L << 50, change));

    assertTrue(sent.length <= NotebookLimits.MAX_LIVE_MESSAGE_BYTES, "was " + sent.length);
    assertTrue(passedOn.length <= NotebookLimits.MAX_LIVE_MESSAGE_BYTES, "was " + passedOn.length);
  }

  private static List<UUID> people(int count) {
    return LongStream.range(0, count).mapToObj(index -> new UUID(~index, ~index)).toList();
  }

  @Test
  void whoACardIsGivenToIsCheckedOnArrival() {
    String json =
        "{\"t\":\"change\",\"board\":\"b\",\"n\":1,\"change\":{\"t\":\"replace_card\",\"card\":\"c\","
            + "\"content\":{\"title\":\"T\",\"people\":[\"me\",7,null,\"%1$s\",\"%1$s\"],\"subtasks\":["
            + "{\"text\":\" \",\"person\":\"%1$s\"},{\"text\":\"a\",\"person\":\"nobody\"},"
            + "{\"text\":\"b\",\"person\":\"%1$s\"}]}}}";
    Card expected =
        new Card(
            "T",
            "",
            false,
            null,
            "",
            List.of(new Subtask("a", false), new Subtask("b", false, BEA)),
            "",
            List.of(BEA));
    assertEquals(
        Optional.of(
            new LiveRequest.Change("b", 1, new BoardChange.ReplaceCard("c", expected, null))),
        LiveMessages.readRequest(utf8(json.formatted(BEA))));
  }

  /** Copies and private notebooks are read and written by the notebook file's format. */
  @Test
  void copiesAreGivenToNobody() {
    SharedContent copy = SharedContent.card(CARD, List.of(HUB));
    String json = new String(copy.encode(), StandardCharsets.UTF_8);
    assertFalse(json.contains(BEA.toString()), json);
    assertEquals(CARD.withoutPeople(), NotebookJson.readCard(LiveJson.writeCard(CARD)));
  }

  @Test
  void boardsReadWithLimitsAndFreshIdsWhereTheyAreMissing() {
    String json =
        "{\"title\":\"B\\u00a7c\",\"columns\":[{\"id\":\"k\",\"title\":\"K\",\"cards\":["
            + "{\"id\":\"c\",\"title\":\"1\"},{\"id\":\"c\",\"title\":\"2\"},{\"title\":\"3\","
            + "\"place\":\"nowhere\"}]},{\"id\":\"BAD!\"}],\"places\":[{\"id\":\"unused\"}]}";
    LiveContent read = LiveJson.read(utf8(json)).orElseThrow();
    assertEquals("Bc", read.title());
    Set<String> ids = new HashSet<>();
    for (LiveColumn column : read.columns()) {
      assertTrue(ids.add(column.id()));
      column.cards().forEach(card -> assertTrue(ids.add(card.id())));
    }
    assertEquals(5, ids.size());
    assertFalse(ids.contains(""));
    assertEquals(List.of(), read.places());
    assertEquals("", read.columns().getFirst().cards().get(2).card().place());
    assertTrue(LiveJson.read(new byte[NotebookLimits.MAX_LIVE_BOARD_BYTES + 1]).isEmpty());
  }

  /** A full board as people fill it: two lines of text, and 5 to 10 subtasks on every other one. */
  @Test
  void aRealisticFullBoardFitsWithRoomToSpare() {
    List<Column> columns = new ArrayList<>();
    for (int column = 0; column < 5; column++) {
      List<Card> cards = new ArrayList<>();
      for (int card = 0; card < NotebookLimits.MAX_CARDS_PER_BOARD / 5; card++) {
        List<Subtask> subtasks = new ArrayList<>();
        for (int subtask = 0; card % 2 == 0 && subtask < 5 + card % 6; subtask++) {
          subtasks.add(new Subtask("Step " + subtask + " of the plan", subtask % 3 == 0));
        }
        cards.add(
            new Card(
                "Card " + column + "-" + card + " with a title long enough to wrap",
                "Some notes about it\nX 120 Y 64 Z -340, bring 3 stacks of logs",
                card % 3 == 0,
                Dye.LIME,
                "minecraft:iron_ingot",
                subtasks,
                ""));
      }
      columns.add(new Column("Column " + column, cards));
    }
    LiveContent content = LiveContent.of(new Board("Full board", columns), List.of());
    int bytes = LiveJson.write(content).length;
    System.out.println("[notebook-measure] realistic 500-card board: " + bytes + " bytes");
    assertTrue(bytes < NotebookLimits.MAX_LIVE_BOARD_BYTES / 2, "was " + bytes);
    measure(content);
  }

  /** What one change costs the server on that board, and what travels (shown, not checked). */
  private static void measure(LiveContent content) {
    LiveCard card = content.columns().getFirst().cards().getFirst();
    String target = content.columns().getLast().id();
    String board = LiveIds.newId();
    for (BoardChange change :
        List.of(
            new BoardChange.MoveCard(card.id(), target, LiveIds.NONE),
            new BoardChange.ReplaceCard(card.id(), card.card(), null))) {
      int up = LiveMessages.write(new LiveRequest.Change(board, 100, change)).length;
      int down = LiveMessages.write(new LiveUpdate.Changed(board, 100, change)).length;
      int answer = LiveMessages.write(new LiveUpdate.Applied(board, 100, 100)).length;
      long start = 0;
      for (int run = -MEASURED_RUNS; run < MEASURED_RUNS; run++) {
        if (run == 0) {
          start = System.nanoTime();
        }
        content.apply(change);
        LiveMessages.write(new LiveUpdate.Changed(board, 100, change));
      }
      System.out.printf(
          "[notebook-measure] %s: %d bytes up, %d to each viewer, %d back; %.1f µs%n",
          change.getClass().getSimpleName(),
          up,
          down,
          answer,
          (System.nanoTime() - start) / 1e3 / MEASURED_RUNS);
    }
    long start = 0;
    for (int run = -MEASURED_WRITES; run < MEASURED_WRITES; run++) {
      if (run == 0) {
        start = System.nanoTime();
      }
      LiveJson.write(content);
    }
    System.out.printf(
        "[notebook-measure] writing the whole board: %.2f ms%n",
        (System.nanoTime() - start) / 1e6 / MEASURED_WRITES);
  }

  @Test
  void savedBoardsAndNewsSurviveTheDisk() {
    LiveContent content =
        LiveContent.of(new Board("Base", List.of(new Column("K", List.of(CARD)))), List.of(HUB));
    StoredBoard board =
        new StoredBoard(
            "b",
            BEA,
            "Bea",
            List.of(new LiveUpdate.Member(new UUID(3, 4), "Carl", LiveRole.EDIT, false)),
            12,
            content);
    assertEquals(Optional.of(board), StoredBoard.read(board.write()));
    StoredNotice notice =
        new StoredNotice(
            BEA, new LiveUpdate.Unlisted("b", LiveUpdate.Reason.REMOVED, "Base", "Alex"));
    assertEquals(Optional.of(notice), StoredNotice.read(notice.write()));
    assertTrue(StoredBoard.read(utf8("{\"id\":\"b\"}")).isEmpty());
    assertTrue(StoredBoard.read(utf8("nonsense")).isEmpty());
  }
}
