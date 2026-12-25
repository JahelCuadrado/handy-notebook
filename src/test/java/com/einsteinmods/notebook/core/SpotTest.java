package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpotTest {
  private static final String ICON = "minecraft:soul_sand";

  private static Spot at(int x, String dimension, String name) {
    return new Spot(x, 64, -30, dimension, name, ICON);
  }

  @Test
  void aPlaceKeepsTheBlockTheDimensionAndTheName() {
    Place place = at(120, Place.NETHER, "Soul Sand Valley").toPlace(List.of());
    assertEquals(
        new Place(place.id(), "Soul Sand Valley", 120, 64, -30, Place.NETHER, ICON, null), place);
  }

  @Test
  void aSpotCalledAnotherWayIsStillTheSameBlock() {
    Spot spot = at(120, Place.NETHER, "Nether Wastes").called("Nether Fortress", "minecraft:brush");
    assertEquals(new Spot(120, 64, -30, Place.NETHER, "Nether Fortress", "minecraft:brush"), spot);
  }

  @Test
  void aRepeatedNameGetsTheNextFreeNumber() {
    List<Place> places = new ArrayList<>();
    for (int x = 0; x < 3; x++) {
      places.add(at(x, Place.OVERWORLD, "Plains").toPlace(places));
    }
    assertEquals(
        List.of("Plains", "Plains 2", "Plains 3"), places.stream().map(Place::name).toList());
    places.remove(1);
    assertEquals("Plains 2", at(9, Place.OVERWORLD, "Plains").toPlace(places).name());
  }

  @Test
  void aLongRepeatedNameKeepsItsNumber() {
    String longest = "x".repeat(NotebookLimits.MAX_TITLE_LENGTH);
    Place first = at(0, Place.OVERWORLD, longest).toPlace(List.of());
    Place second = at(1, Place.OVERWORLD, longest).toPlace(List.of(first));
    assertEquals("x".repeat(NotebookLimits.MAX_TITLE_LENGTH - 2) + " 2", second.name());
  }

  @Test
  void onlyTheSameBlockOfTheSameDimensionIsAlreadySaved() {
    Spot spot = at(5, Place.OVERWORLD, "Plains");
    Place saved = spot.toPlace(List.of());
    assertEquals(saved, spot.savedIn(List.of(saved)));
    assertNull(at(6, Place.OVERWORLD, "Plains").savedIn(List.of(saved)));
    assertNull(at(5, Place.NETHER, "Plains").savedIn(List.of(saved)));
  }
}
