package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PinTest {
  private static final Pin PIN = new Pin(2_500, 10_000);
  private static final Card CARD = new Card("Beacon", "", false).withPin(PIN);
  private static final StickyNote NOTE = new StickyNote("Buy bread", Dye.LIME, 10, 20, PIN);

  private static Notebook notebook(Card card, StickyNote note) {
    Board board = new Board("Base", List.of(new Column("To do", List.of(card))));
    return new Notebook(List.of(board), List.of(new NoteBoard("", "", List.of(note))));
  }

  @Test
  void aDroppedPinComesBackWhereItWasLeft() {
    int roomX = 960 - 116;
    int roomY = 540 - 70;
    for (int left = 0; left <= roomX; left++) {
      assertEquals(left, Pin.at(left, 0, roomX, roomY).left(roomX));
    }
    for (int top = 0; top <= roomY; top++) {
      assertEquals(top, Pin.at(0, top, roomX, roomY).top(roomY));
    }
  }

  @Test
  void aPinIsAlwaysWholeOnScreen() {
    assertEquals(new Pin(0, Pin.SPAN), new Pin(-5, 99_999));
    assertEquals(new Pin(0, Pin.SPAN), Pin.at(-40, 900, 200, 100));
    assertEquals(0, PIN.left(-20), "wider than the window: from its left edge");
    assertEquals(new Pin(0, 0), Pin.at(30, 30, -20, 0));
    assertEquals(50, PIN.left(200));
    assertEquals(100, PIN.top(100));
  }

  @Test
  void newPinsTakeAFreeSpot() {
    List<Pin> taken = new ArrayList<>();
    for (int count = 0; count < Pin.MAX; count++) {
      Pin next = Pin.next(taken);
      assertFalse(taken.contains(next));
      taken.add(next);
    }
    Pin freed = taken.remove(1);
    assertEquals(freed, Pin.next(taken));
  }

  @Test
  void findsMovesAndUnpins() {
    Notebook notebook = notebook(CARD, NOTE);
    List<Pinned> pinned = notebook.pinned();
    assertEquals(List.of(new Pinned.OfCard(CARD, PIN), new Pinned.OfNote(NOTE, PIN)), pinned);
    Pin moved = new Pin(1, 2);
    Notebook next = notebook.withPin(pinned.get(0), moved).withPin(pinned.get(1), null);
    assertEquals(notebook(CARD.withPin(moved), NOTE.withPin(null)), next);
    assertSame(next, next.withPin(pinned.get(0), null), "that card is no longer there");
  }

  @Test
  void showsAtMostFive() {
    Board board = new Board("Base", List.of(new Column("", List.of(CARD, CARD, CARD, CARD))));
    NoteBoard notes = new NoteBoard("", "", List.of(NOTE, NOTE));
    assertEquals(Pin.MAX, new Notebook(List.of(board), List.of(notes)).pinned().size());
  }

  @Test
  void everyChangeOfACardOrNoteKeepsItsPin() {
    Card card = new Card("a", "", false, null, "", List.of(new Subtask("s", false)), "");
    Card pinned = card.withPin(PIN);
    assertEquals(PIN, pinned.withDone(true).pin());
    assertEquals(PIN, pinned.withSubtaskDone(0, true).pin());
    assertEquals(PIN, pinned.withPlace("").pin());
    assertEquals(PIN, pinned.withoutPeople().pin());
    assertEquals(PIN, NOTE.at(1, 1).pin());
  }

  @Test
  void theFileKeepsPins() throws NotebookFormatException {
    Notebook notebook = notebook(CARD, NOTE);
    assertEquals(notebook, NotebookJson.read(NotebookJson.write(notebook)));
    assertEquals(notebook, NotebookJson.read(NotebookJson.writeCompact(notebook)));
    assertFalse(
        NotebookJson.write(notebook(CARD.withPin(null), NOTE.withPin(null))).contains("pin"));
  }

  @Test
  void aPinsPaperFollowsTheSettingsUntilItsButtonIsUsed() {
    for (boolean byDefault : List.of(true, false)) {
      assertEquals(byDefault, PinPaper.DEFAULT.clear(byDefault));
      PinPaper chosen = PinPaper.DEFAULT.flipped(byDefault);
      assertEquals(!byDefault, chosen.clear(byDefault));
      assertEquals(!byDefault, chosen.clear(!byDefault), "its own, whatever the settings say");
      assertEquals(PinPaper.DEFAULT, chosen.flipped(byDefault));
    }
  }

  @Test
  void theFileKeepsThePaper() throws NotebookFormatException {
    for (PinPaper paper : PinPaper.values()) {
      Pin pin = PIN.withPaper(paper);
      Place place = new Place("p", "Home", 1, 2, 3, Place.OVERWORLD, "", null);
      Notebook notebook =
          new Notebook(
                  List.of(),
                  List.of(new NoteBoard("", "", List.of(NOTE.withPin(pin)))),
                  List.of(place))
              .withItemPin(new ItemRef("", "p"), pin);
      assertEquals(notebook, NotebookJson.read(NotebookJson.write(notebook)));
      assertEquals(List.of(pin, pin), notebook.pinned().stream().map(Pinned::pin).toList());
    }
  }

  @Test
  void aNewPinNeverCoversASeeThroughOne() {
    Pin first = Pin.next(List.of()).withPaper(PinPaper.CLEAR);
    assertFalse(Pin.next(List.of(first)).withPaper(PinPaper.CLEAR).equals(first));
  }

  @Test
  void aDamagedPinIsCleaned() throws NotebookFormatException {
    String file =
        """
        {"version": 1, "note_boards": [{"notes": [
          {"text": "a", "pin": {"x": -4, "y": 1e300}},
          {"text": "b", "pin": {"x": "left"}},
          {"text": "c", "pin": 7}]}]}
        """;
    List<StickyNote> notes = NotebookJson.read(file).noteBoards().getFirst().notes();
    assertEquals(new Pin(0, Pin.SPAN), notes.get(0).pin());
    assertEquals(new Pin(0, 0), notes.get(1).pin());
    assertNull(notes.get(2).pin());
  }

  /** Nobody can put something on another player's screen. */
  @Test
  void sharesNeverCarryPins() {
    Notebook notebook = notebook(CARD, NOTE);
    Board board = notebook.boards().getFirst();
    List<SharedContent> all =
        List.of(
            SharedContent.card(CARD, List.of()),
            SharedContent.column(board.columns().getFirst(), List.of()),
            SharedContent.board(board, List.of()),
            SharedContent.note(NOTE),
            SharedContent.noteBoard(notebook.noteBoards().getFirst()));
    byte[] forged =
        NotebookJson.writeCompact(notebook).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    for (SharedContent shared : all) {
      assertTrue(shared.content().pinned().isEmpty(), shared.kind() + " sent");
      SharedContent received = SharedContent.decode(shared.kind().ordinal(), forged).orElseThrow();
      assertTrue(received.content().pinned().isEmpty(), shared.kind() + " received");
    }
  }

  private static final Place HOME = new Place("home", "Home", 1, 2, 3, Place.OVERWORLD, "", null);
  private static final ItemRef OWN = ItemRef.ownPlace("home");
  private static final ItemRef SHARED = new ItemRef("b1", "c1");

  private static Notebook withPlaces() {
    return new Notebook(List.of(), List.of(), List.of(HOME));
  }

  @Test
  void placesAndSharedThingsArePinnedByTheirId() {
    Notebook pinned = withPlaces().withItemPin(OWN, PIN).withItemPin(SHARED, PIN);
    assertEquals(
        List.of(new Pinned.OfItem(OWN, PIN), new Pinned.OfItem(SHARED, PIN)), pinned.pinned());
    Pin moved = new Pin(1, 2);
    Notebook next = pinned.withPin(pinned.pinned().get(1), moved);
    assertEquals(moved, next.itemPin(SHARED));
    assertEquals(PIN, next.itemPin(OWN));
    assertNull(next.withPin(next.pinned().getFirst(), null).itemPin(OWN));
    assertSame(pinned, pinned.withPin(new Pinned.OfItem(new ItemRef("b1", "x"), PIN), moved));
    assertEquals(List.of(new ItemPin(OWN, PIN)), pinned.withoutPinsOf("b1").itemPins());
  }

  @Test
  void aDeletedPlaceIsUnpinnedAndAnyOtherChangeKeepsThePins() {
    Notebook pinned = withPlaces().withItemPin(OWN, PIN).withItemPin(SHARED, PIN);
    assertEquals(List.of(new ItemPin(SHARED, PIN)), pinned.withPlaceRemoved(0).itemPins());
    List<ItemPin> both = pinned.itemPins();
    SharedContent card = SharedContent.card(CARD, List.of(HOME));
    SharedContent board =
        SharedContent.board(new Board("S", List.of(Column.named("a"))), List.of());
    LiveContent places = LiveContent.ofPlaces("P", "", List.of(HOME.withId("other")));
    for (Notebook next :
        List.of(
            pinned.withBoardAdded("New"),
            pinned.withNoteBoardAdded(NoteBoard.FIRST),
            pinned.withNoteAdded(0, NOTE),
            pinned.withPlaceAdded(HOME),
            pinned.withPlaceReplaced(0, HOME),
            card.addTo(pinned, 0, 0, "Received").orElseThrow(),
            board.addTo(pinned, 0, 0, "Received").orElseThrow(),
            places.addTo(pinned).orElseThrow(),
            LiveContent.of(new Board("L", List.of()), List.of()).addTo(pinned).orElseThrow())) {
      assertEquals(both, next.itemPins());
    }
  }

  @Test
  void theFileKeepsItemPinsAndCleansDamagedOnes() throws NotebookFormatException {
    Notebook notebook = withPlaces().withItemPin(OWN, PIN).withItemPin(SHARED, PIN);
    assertEquals(notebook, NotebookJson.read(NotebookJson.write(notebook)));
    String file =
        """
        {"version": 1, "places": [{"id": "home", "name": "Home"}], "pins": [
          {"item": "home", "x": 5, "y": 6}, {"item": "home"}, {"item": "gone"}, 7, {},
          {"board": "../b", "item": "home"}, {"board": "b", "item": "A B"},
          {"board": "b", "item": "c", "x": 1e300}]}
        """;
    assertEquals(
        List.of(
            new ItemPin(OWN, new Pin(5, 6)),
            new ItemPin(new ItemRef("b", "c"), new Pin(Pin.SPAN, 0))),
        NotebookJson.read(file).itemPins());
  }

  @Test
  void sharesNeverCarryItemPins() {
    Notebook notebook = withPlaces().withItemPin(OWN, PIN);
    byte[] forged =
        NotebookJson.writeCompact(notebook).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    SharedContent received =
        SharedContent.decode(SharedContent.Kind.PLACE.ordinal(), forged).orElseThrow();
    assertTrue(received.content().pinned().isEmpty());
  }
}
