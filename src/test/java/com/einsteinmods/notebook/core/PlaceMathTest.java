package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlaceMathTest {
  @Test
  void overworldToNetherDividesByEightRoundingDown() {
    assertEquals(100, PlaceMath.equivalent(Place.OVERWORLD, 800));
    assertEquals(-30, PlaceMath.equivalent(Place.OVERWORLD, -240));
    assertEquals(-1, PlaceMath.equivalent(Place.OVERWORLD, -1));
    assertEquals(-1, PlaceMath.equivalent(Place.OVERWORLD, -8));
    assertEquals(-2, PlaceMath.equivalent(Place.OVERWORLD, -9));
    assertEquals(0, PlaceMath.equivalent(Place.OVERWORLD, 7));
    assertEquals(
        NotebookLimits.MAX_COORDINATE / 8,
        PlaceMath.equivalent(Place.OVERWORLD, NotebookLimits.MAX_COORDINATE));
  }

  @Test
  void netherToOverworldMultipliesByEight() {
    assertEquals(800, PlaceMath.equivalent(Place.NETHER, 100));
    assertEquals(-8, PlaceMath.equivalent(Place.NETHER, -1));
  }

  @Test
  void equivalentsStayInsideTheWorld() {
    // Nether 3,750,000 is Overworld 30,000,000: just outside (the last block is 29,999,999).
    assertEquals(PlaceMath.WORLD_MAX, PlaceMath.equivalent(Place.NETHER, 3_750_000));
    assertEquals(29_999_992, PlaceMath.equivalent(Place.NETHER, 3_749_999));
    assertEquals(
        PlaceMath.WORLD_MAX, PlaceMath.equivalent(Place.NETHER, NotebookLimits.MAX_COORDINATE));
    assertEquals(
        PlaceMath.WORLD_MIN, PlaceMath.equivalent(Place.NETHER, -NotebookLimits.MAX_COORDINATE));
    assertEquals(-30_000_000, PlaceMath.equivalent(Place.NETHER, -3_750_000));
    assertEquals(
        -NotebookLimits.MAX_COORDINATE / 8,
        PlaceMath.equivalent(Place.OVERWORLD, -NotebookLimits.MAX_COORDINATE));
  }

  @Test
  void distanceOnlyInThePlacesDimension() {
    assertTrue(PlaceMath.showsDistance(Place.OVERWORLD, Place.OVERWORLD));
    assertTrue(PlaceMath.showsDistance("mymod:moon", "mymod:moon"));
    assertFalse(PlaceMath.showsDistance(Place.OVERWORLD, Place.NETHER));
    assertFalse(PlaceMath.showsDistance(Place.NETHER, Place.OVERWORLD));
    assertFalse(PlaceMath.showsDistance(Place.END, Place.OVERWORLD));
    assertFalse(PlaceMath.showsDistance("", Place.OVERWORLD));
  }

  @Test
  void onlyOverworldAndNetherHaveACounterpart() {
    assertEquals(Place.NETHER, PlaceMath.counterpart(Place.OVERWORLD));
    assertEquals(Place.OVERWORLD, PlaceMath.counterpart(Place.NETHER));
    assertNull(PlaceMath.counterpart(Place.END));
    assertNull(PlaceMath.counterpart("mymod:moon"));
  }

  @Test
  void distanceIsHorizontalAndRounded() {
    assertEquals(120, PlaceMath.distance(800, -360, 800, -240));
    assertEquals(5, PlaceMath.distance(0, 0, 3, 4));
    assertEquals(1, PlaceMath.distance(0, 0, 1, 1));
    assertEquals(0, PlaceMath.distance(7, 7, 7, 7));
    long corner = NotebookLimits.MAX_COORDINATE;
    assertEquals(
        Math.round(Math.sqrt(2) * 2 * corner),
        PlaceMath.distance((int) -corner, (int) -corner, (int) corner, (int) corner));
  }

  @Test
  void aPlaceSouthOfThePlayerIsSouth() {
    // The player 120 blocks north (-Z) of the place.
    assertEquals(Compass.SOUTH, PlaceMath.direction(800, -360, 800, -240));
  }

  @Test
  void allEightDirections() {
    assertEquals(Compass.NORTH, PlaceMath.direction(0, 0, 0, -10));
    assertEquals(Compass.NORTH_EAST, PlaceMath.direction(0, 0, 10, -10));
    assertEquals(Compass.EAST, PlaceMath.direction(0, 0, 10, 0));
    assertEquals(Compass.SOUTH_EAST, PlaceMath.direction(0, 0, 10, 10));
    assertEquals(Compass.SOUTH, PlaceMath.direction(0, 0, 0, 10));
    assertEquals(Compass.SOUTH_WEST, PlaceMath.direction(0, 0, -10, 10));
    assertEquals(Compass.WEST, PlaceMath.direction(0, 0, -10, 0));
    assertEquals(Compass.NORTH_WEST, PlaceMath.direction(0, 0, -10, -10));
    assertNull(PlaceMath.direction(5, 5, 5, 5));
  }

  @Test
  void sectorsChangeAtTwentyTwoAndAHalfDegrees() {
    // tan(22.5°) = 0.41421356…: just under stays north, just over is north-east.
    assertEquals(Compass.NORTH, PlaceMath.direction(0, 0, 41_421, -100_000));
    assertEquals(Compass.NORTH_EAST, PlaceMath.direction(0, 0, 41_422, -100_000));
    // And the other side of each diagonal, all the way round.
    assertEquals(Compass.EAST, PlaceMath.direction(0, 0, 100_000, -41_421));
    assertEquals(Compass.NORTH_EAST, PlaceMath.direction(0, 0, 100_000, -41_422));
    assertEquals(Compass.SOUTH, PlaceMath.direction(0, 0, -41_421, 100_000));
    assertEquals(Compass.SOUTH_WEST, PlaceMath.direction(0, 0, -41_422, 100_000));
    assertEquals(Compass.NORTH, PlaceMath.direction(0, 0, -41_421, -100_000));
    assertEquals(Compass.NORTH_WEST, PlaceMath.direction(0, 0, -41_422, -100_000));
  }

  @Test
  void farApartDirectionsDoNotOverflow() {
    int far = NotebookLimits.MAX_COORDINATE;
    assertEquals(Compass.SOUTH_EAST, PlaceMath.direction(-far, -far, far, far));
  }
}
