package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class PlacesTest {
  private static Place base() {
    return new Place("base", "Base", 800, 64, -240, Place.OVERWORLD, "", null);
  }

  @Test
  void addsFindsReplacesAndRemovesPlaces() {
    Notebook notebook = Notebook.EMPTY.withPlaceAdded(base());
    assertEquals(base(), notebook.place("base"));
    assertEquals(0, notebook.placeIndex("base"));
    assertNull(notebook.place("other"));
    assertNull(notebook.place(""));

    Place moved = new Place("ignored", "Main base", 1, 2, 3, Place.NETHER, "", Dye.RED);
    Notebook renamed = notebook.withPlaceReplaced(0, moved);
    Place replaced = renamed.place("base");
    assertEquals("Main base", replaced == null ? null : replaced.name());
    assertNull(renamed.place("ignored"));

    assertEquals(List.of(), renamed.withPlaceRemoved(0).places());
  }

  @Test
  void aTakenIdGetsANewOne() {
    Notebook notebook = Notebook.EMPTY.withPlaceAdded(base()).withPlaceAdded(base());
    assertEquals(2, notebook.places().size());
    assertNotEquals(notebook.places().get(0).id(), notebook.places().get(1).id());
  }

  @Test
  void placesAreClampedToTheLimit() {
    List<Place> places = new ArrayList<>();
    for (int place = 0; place < NotebookLimits.MAX_PLACES; place++) {
      places.add(new Place("p" + place, "P", 0, 0, 0, Place.OVERWORLD, "", null));
    }
    Notebook full = new Notebook(List.of(), List.of(), places);
    assertFalse(full.canAddPlace());
    assertSame(full, full.withPlaceAdded(base()));
  }

  @Test
  void placesAreBuiltCleaned() {
    Place place =
        new Place("Not An Id", " A\tname§ ", 40_000_000, 0, -40_000_000, "bad", "x", null);
    assertEquals(NotebookLimits.placeId(place.id()), place.id());
    assertFalse(place.id().isEmpty());
    assertEquals("A name", place.name());
    assertEquals(NotebookLimits.MAX_COORDINATE, place.x());
    assertEquals(-NotebookLimits.MAX_COORDINATE, place.z());
    assertEquals(Place.OVERWORLD, place.dimension());
    assertEquals("", place.icon());
    String id = Place.newId();
    assertEquals(NotebookLimits.MAX_PLACE_ID_LENGTH, id.length());
    assertEquals(id, NotebookLimits.placeId(id));
  }

  @Test
  void aCardLinkedToADeletedPlaceKeepsWorkingWithoutIt() {
    Card linked = new Card("Visit", "", false, null, "", List.of(), "base");
    Board board = Board.named("B").withColumnAdded("C").withCardAdded(0, linked);
    Notebook notebook = Notebook.EMPTY.withPlaceAdded(base()).withBoardAdded("B");
    notebook = notebook.withBoardReplaced(0, board);
    assertEquals(base(), notebook.place(linked.place()));

    Notebook deleted = notebook.withPlaceRemoved(0);
    Card kept = deleted.boards().getFirst().columns().getFirst().cards().getFirst();
    assertEquals(linked, kept);
    assertNull(deleted.place(kept.place()));
  }

  @Test
  void cardsKeepTheirLinkWhenTicked() {
    Card linked = new Card("Visit", "", false, null, "", List.of(), "base");
    assertEquals("base", linked.withDone(true).place());
    assertEquals("", new Card("Bad", "", false, null, "", List.of(), "B A D").place());
  }

  @Test
  void typedCoordinatesAreWholeNumbersWithinTheBorder() {
    assertEquals(OptionalInt.of(800), NotebookLimits.typedCoordinate("800"));
    assertEquals(OptionalInt.of(-240), NotebookLimits.typedCoordinate(" -240 "));
    assertEquals(OptionalInt.of(0), NotebookLimits.typedCoordinate("-0"));
    assertEquals(
        OptionalInt.of(NotebookLimits.MAX_COORDINATE), NotebookLimits.typedCoordinate("30000000"));
    assertEquals(
        OptionalInt.of(-NotebookLimits.MAX_COORDINATE),
        NotebookLimits.typedCoordinate("-30000000"));
    for (String bad :
        List.of(
            "",
            "-",
            "+5",
            "1.5",
            "1e3",
            "12a",
            "--1",
            "1-",
            "999999999",
            "٣",
            "30000001",
            "-30000001",
            "40000000",
            "-99999999")) {
      assertEquals(OptionalInt.empty(), NotebookLimits.typedCoordinate(bad), bad);
    }
  }
}
