package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NotebookJsonTest {
  private static Notebook sample() {
    Board base =
        Board.named("Base")
            .withColumnAdded("Projects")
            .withColumnAdded("Done")
            .withCardAdded(0, new Card("Iron farm", "Near spawn\nY 64, \"quoted\"", false))
            .withCardAdded(1, new Card("Portal", "", true))
            .withCardAdded(
                1,
                new Card(
                    "Beacon",
                    "",
                    false,
                    Dye.LIGHT_BLUE,
                    "minecraft:beacon",
                    List.of(new Subtask("Wither", true), new Subtask("Pyramid", false)),
                    "base-1"))
            .withCardAdded(1, new Card("Lost", "", false, null, "", List.of(), "deleted-place"));
    return Notebook.EMPTY
        .withBoardAdded("Base")
        .withBoardReplaced(0, base)
        .withBoardAdded("Empty board")
        .withBoardAdded("With icon", "minecraft:beacon", List.of())
        .withNoteBoardAdded(
            new NoteBoard(
                "Trips", "minecraft:map", List.of(new StickyNote("North", Dye.BLUE, 5, 6))))
        .withNoteAdded(0, new StickyNote("Buy\nbones", Dye.YELLOW, 10, 20))
        .withNoteAdded(0, new StickyNote("", Dye.BLACK, 300, 0))
        .withPlaceAdded(
            new Place(
                "base-1", "Base", 800, 64, -240, Place.OVERWORLD, "minecraft:compass", Dye.RED))
        .withPlaceAdded(new Place("fortress", "Fortress", -1, 70, 12, Place.NETHER, "", null))
        .withPlaceAdded(new Place("modded", "Moon", 5, 6, 7, "spacemod:moon_2", "", null));
  }

  @Test
  void roundTripKeepsEverything() throws NotebookFormatException {
    Notebook notebook = sample();
    String json = NotebookJson.write(notebook);
    assertTrue(json.contains("\"version\": 1"), json);
    assertEquals(notebook, NotebookJson.read(json));
  }

  @Test
  void unknownFieldsAreIgnored() throws NotebookFormatException {
    String json =
        """
        {"version": 1, "places": {"a": 1}, "notes": [{"text": "n", "pinned": true}],
         "boards": [{"title": "B", "color": "red", "columns": [{"title": "C", "extra": [1, 2],
           "cards": [{"title": "T", "text": "x", "done": true, "link": "minecraft:stone",
             "subtasks": [{"text": "s", "due": 3}]}]}]}]}
        """;
    Card card = new Card("T", "x", true, null, "", List.of(new Subtask("s", false)));
    Notebook expected =
        new Notebook(
            List.of(new Board("B", List.of(new Column("C", List.of(card))))),
            List.of(
                NoteBoard.FIRST.withNoteAdded(
                    new StickyNote("n", StickyNote.DEFAULT_COLOR, 0, 0))));
    assertEquals(expected, NotebookJson.read(json));
  }

  /** A file exactly as the first version of the mod wrote it: nothing is lost, nothing added. */
  @Test
  void readsFilesWrittenBeforeColoursIconsSubtasksAndNotes() throws NotebookFormatException {
    String json =
        """
        {
          "version": 1,
          "boards": [
            {
              "title": "Base",
              "columns": [
                {
                  "title": "Projects",
                  "cards": [
                    {
                      "title": "Iron farm",
                      "text": "Near spawn",
                      "done": true
                    }
                  ]
                }
              ]
            }
          ]
        }""";
    Notebook expected =
        new Notebook(
            List.of(
                new Board(
                    "Base",
                    List.of(
                        new Column(
                            "Projects", List.of(new Card("Iron farm", "Near spawn", true)))))),
            List.of());
    Notebook read = NotebookJson.read(json);
    assertEquals(expected, read);
    String rewritten = NotebookJson.write(read);
    assertFalse(rewritten.contains("\"color\""), rewritten);
    assertFalse(rewritten.contains("\"icon\""), rewritten);
    assertFalse(rewritten.contains("\"subtasks\""), rewritten);
    assertFalse(rewritten.contains("\"place\""), rewritten);
  }

  /** A file as the second version wrote it (notes, card details, no places): nothing is lost. */
  @Test
  void readsFilesWrittenBeforePlaces() throws NotebookFormatException {
    String json =
        """
        {"version": 1, "boards": [{"title": "Base", "columns": [{"title": "Projects", "cards": [
          {"title": "Beacon", "text": "", "done": false, "color": "red",
           "icon": "minecraft:beacon", "subtasks": [{"text": "Wither", "done": true}]}]}]}],
         "notes": [{"text": "Buy bones", "color": "yellow", "x": 10, "y": 20}]}
        """;
    Card beacon =
        new Card(
            "Beacon", "", false, Dye.RED, "minecraft:beacon", List.of(new Subtask("Wither", true)));
    Notebook expected =
        new Notebook(
            List.of(new Board("Base", List.of(new Column("Projects", List.of(beacon))))),
            List.of(NoteBoard.FIRST.withNoteAdded(new StickyNote("Buy bones", Dye.YELLOW, 10, 20))),
            List.of());
    Notebook read = NotebookJson.read(json);
    assertEquals(expected, read);
    assertEquals(read, NotebookJson.read(NotebookJson.write(read)));
  }

  @Test
  void badPlacesReadCleaned() throws NotebookFormatException {
    String json =
        """
        {"version": 1, "places": [
          {"id": "a", "name": "Far\\nout§", "x": 99999999999, "y": -4e7, "z": "12",
           "dimension": "The Nether", "icon": "Stone", "color": "teal"},
          {"id": "a", "name": "Same id", "x": 1.9, "y": -1.9, "z": 3},
          {"id": "Bad Id!", "dimension": "mymod:deep/caves"},
          "not a place"],
         "boards": [{"columns": [{"cards": [{"title": "t", "place": "NOT/VALID"}]}]}]}
        """;
    Notebook read = NotebookJson.read(json);
    List<Place> places = read.places();
    assertEquals(3, places.size());
    assertEquals(
        new Place(
            "a",
            "Far out",
            NotebookLimits.MAX_COORDINATE,
            -NotebookLimits.MAX_COORDINATE,
            0,
            Place.OVERWORLD,
            "",
            null),
        places.get(0));
    Place repeated = places.get(1);
    assertNotEquals("a", repeated.id());
    assertEquals("Same id", repeated.name());
    assertEquals(List.of(1, -1, 3), List.of(repeated.x(), repeated.y(), repeated.z()));
    Place badId = places.get(2);
    assertEquals(NotebookLimits.placeId(badId.id()), badId.id());
    assertFalse(badId.id().isEmpty());
    assertEquals("mymod:deep/caves", badId.dimension());
    assertEquals("", read.boards().getFirst().columns().getFirst().cards().getFirst().place());
  }

  @Test
  void clampsPlacesOnRead() throws NotebookFormatException {
    StringBuilder json = new StringBuilder("{\"version\": 1, \"places\": [");
    for (int place = 0; place < NotebookLimits.MAX_PLACES + 5; place++) {
      json.append(place == 0 ? "" : ",").append("{\"id\": \"p").append(place).append("\"}");
    }
    json.append("]}");
    assertEquals(NotebookLimits.MAX_PLACES, NotebookJson.read(json.toString()).places().size());
  }

  @Test
  void badColoursIconsAndPositionsReadAsDefaults() throws NotebookFormatException {
    String json =
        """
        {"version": 1, "boards": [{"columns": [{"cards": [
          {"title": "a", "color": "rainbow", "icon": "Minecraft:Stone"},
          {"title": "b", "color": 3, "icon": "stone", "subtasks": "none"},
          {"title": "c", "color": "RED", "icon": "minecraft:../x\u00A7"}]}]}],
         "notes": [7, {"text": "n", "color": "teal", "x": -50, "y": 1e9},
           {"x": "12", "y": 12.7}]}
        """;
    Notebook notebook = NotebookJson.read(json);
    for (Card card : notebook.boards().get(0).columns().get(0).cards()) {
      assertNull(card.color(), card.title());
      assertEquals("", card.icon(), card.title());
      assertEquals(List.of(), card.subtasks(), card.title());
    }
    assertEquals(
        List.of(
            new StickyNote("n", StickyNote.DEFAULT_COLOR, 0, NotebookLimits.MAX_NOTE_POSITION),
            new StickyNote("", StickyNote.DEFAULT_COLOR, 0, 12)),
        notebook.noteBoards().getFirst().notes());
  }

  @Test
  void clampsCorkboardsOnRead() throws NotebookFormatException {
    StringBuilder boards = new StringBuilder();
    for (int board = 0; board < NotebookLimits.MAX_NOTE_BOARDS + 3; board++) {
      boards.append(board == 0 ? "" : ",").append("{\"title\": \"b\", \"icon\": \"../x\"}");
    }
    Notebook notebook =
        NotebookJson.read("{\"version\": 1, \"boards\": [], \"note_boards\": [" + boards + "]}");
    assertEquals(NotebookLimits.MAX_NOTE_BOARDS, notebook.noteBoards().size());
    assertEquals("", notebook.noteBoards().getFirst().icon());
  }

  @Test
  void blankSubtasksAreDroppedOnRead() throws NotebookFormatException {
    String json =
        """
        {"version": 1, "boards": [{"columns": [{"cards": [{"title": "t", "subtasks": [
          {"text": "", "done": true}, {"text": "  ", "done": true}, {"done": true},
          {"text": "Real", "done": true}, {"text": "Also", "done": false}]}]}]}]}
        """;
    Card card = NotebookJson.read(json).boards().get(0).columns().get(0).cards().get(0);
    assertEquals(List.of(new Subtask("Real", true), new Subtask("Also", false)), card.subtasks());
    assertEquals(1, card.subtasksDone());
  }

  @Test
  void clampsSubtasksAndNotesOnRead() throws NotebookFormatException {
    StringBuilder subtasks = new StringBuilder();
    for (int subtask = 0; subtask < NotebookLimits.MAX_SUBTASKS + 5; subtask++) {
      subtasks.append(subtask == 0 ? "" : ",").append("{\"text\": \"s\", \"done\": true}");
    }
    StringBuilder notes = new StringBuilder();
    for (int note = 0; note < NotebookLimits.MAX_NOTES + 5; note++) {
      notes.append(note == 0 ? "" : ",").append("{\"text\": \"").append(note).append("\"}");
    }
    String longNote = "n".repeat(NotebookLimits.MAX_NOTE_TEXT_LENGTH + 10);
    String json =
        "{\"version\": 1, \"boards\": [{\"columns\": [{\"cards\": [{\"title\": \"t\","
            + " \"subtasks\": ["
            + subtasks
            + "]}]}]}], \"notes\": [{\"text\": \""
            + longNote
            + "\"},"
            + notes
            + "]}";
    Notebook notebook = NotebookJson.read(json);
    Card card = notebook.boards().get(0).columns().get(0).cards().get(0);
    assertEquals(NotebookLimits.MAX_SUBTASKS, card.subtasks().size());
    assertEquals(NotebookLimits.MAX_SUBTASKS, card.subtasksDone());
    assertEquals(NotebookLimits.MAX_NOTES, notebook.noteBoards().getFirst().notes().size());
    assertEquals(
        NotebookLimits.MAX_NOTE_TEXT_LENGTH,
        notebook.noteBoards().getFirst().notes().get(0).text().length());
  }

  @Test
  void wrongTypesReadAsDefaults() throws NotebookFormatException {
    String json =
        """
        {"version": 1, "boards": [7, {"title": 5, "columns": {"no": "array"}},
          {"columns": [{"cards": [{"title": ["x"], "done": "yes"}, "card"]}]}]}
        """;
    Notebook notebook = NotebookJson.read(json);
    assertEquals(2, notebook.boards().size());
    assertEquals(Board.named(""), notebook.boards().get(0));
    assertEquals(
        List.of(new Card("", "", false)), notebook.boards().get(1).columns().get(0).cards());
  }

  @Test
  void textsAreCleanedAndListsClampedOnRead() throws NotebookFormatException {
    StringBuilder cards = new StringBuilder();
    int written = NotebookLimits.MAX_CARDS_PER_BOARD + 20;
    for (int card = 0; card < written; card++) {
      cards.append(card == 0 ? "" : ",").append("{\"title\": \"c").append(card).append("\"}");
    }
    String longTitle = "t".repeat(NotebookLimits.MAX_TITLE_LENGTH + 10);
    String json =
        "{\"version\": 1, \"boards\": [{\"title\": \""
            + longTitle
            + "\", \"columns\": [{\"title\": \"A\", \"cards\": ["
            + cards
            + "]}, {\"title\": \"B\", \"cards\": [{\"title\": \"late\"}]}]}]}";
    Board board = NotebookJson.read(json).boards().get(0);
    assertEquals(NotebookLimits.MAX_TITLE_LENGTH, board.title().length());
    assertEquals(NotebookLimits.MAX_CARDS_PER_BOARD, board.cardCount());
    assertEquals(List.of(), board.columns().get(1).cards());
  }

  @Test
  void clampsBoardsAndColumns() throws NotebookFormatException {
    StringBuilder columns = new StringBuilder();
    for (int column = 0; column < NotebookLimits.MAX_COLUMNS_PER_BOARD + 3; column++) {
      columns.append(column == 0 ? "" : ",").append("{\"title\": \"c\"}");
    }
    StringBuilder boards = new StringBuilder();
    for (int board = 0; board < NotebookLimits.MAX_BOARDS + 3; board++) {
      boards.append(board == 0 ? "" : ",").append("{\"columns\": [").append(columns).append("]}");
    }
    Notebook notebook = NotebookJson.read("{\"version\": 1, \"boards\": [" + boards + "]}");
    assertEquals(NotebookLimits.MAX_BOARDS, notebook.boards().size());
    assertEquals(NotebookLimits.MAX_COLUMNS_PER_BOARD, notebook.boards().get(0).columns().size());
  }

  @Test
  void refusesWhatIsNotANotebook() {
    for (String bad :
        List.of(
            "",
            "{\"version\": 1, \"boards\": [",
            "[]",
            "\"text\"",
            "{boards: []}",
            "{\"version\": 1} trailing",
            "{\"version\": 1, \"boards\": [] // comment\n}",
            "{\"boards\": []}",
            "{\"version\": 0, \"boards\": []}",
            "{\"version\": 1.5, \"boards\": []}",
            "{\"version\": \"1\", \"boards\": []}")) {
      assertThrows(NotebookFormatException.class, () -> NotebookJson.read(bad), bad);
    }
  }

  @Test
  void laterVersionsAreParsedButNotRead() throws NotebookFormatException {
    String json = "{\"version\": 3, \"boards\": [{\"title\": \"B\"}]}";
    NotebookJson.Parsed parsed = NotebookJson.parse(json);
    assertEquals(3, parsed.version());
    assertTrue(parsed.newer());
    assertEquals(Notebook.EMPTY.withBoardAdded("B"), parsed.notebook());
    assertThrows(NotebookFormatException.class, () -> NotebookJson.read(json));
  }

  @Test
  void clampsCardsAcrossTheWholeNotebook() throws NotebookFormatException {
    StringBuilder cards = new StringBuilder();
    for (int card = 0; card < NotebookLimits.MAX_CARDS_PER_BOARD; card++) {
      cards.append(card == 0 ? "" : ",").append("{\"title\": \"c\"}");
    }
    String board = "{\"columns\": [{\"cards\": [" + cards + "]}]}";
    int boards = NotebookLimits.MAX_CARDS_PER_NOTEBOOK / NotebookLimits.MAX_CARDS_PER_BOARD + 2;
    StringBuilder json = new StringBuilder("{\"version\": 1, \"boards\": [");
    for (int index = 0; index < boards; index++) {
      json.append(index == 0 ? "" : ",").append(board);
    }
    Notebook notebook = NotebookJson.read(json.append("]}").toString());
    assertEquals(boards, notebook.boards().size());
    assertEquals(NotebookLimits.MAX_CARDS_PER_NOTEBOOK, notebook.cardCount());
    assertEquals(0, notebook.boards().getLast().cardCount());
  }
}
