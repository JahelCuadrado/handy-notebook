package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TileGridTest {
  private static final int MIN_WIDTH = 80;
  private static final int HEIGHT = 40;
  private static final int GAP = 4;

  @Test
  void fitsAsManyColumnsAsTheWidthHoldsAndWidensTheTiles() {
    TileGrid four = TileGrid.fit(356, MIN_WIDTH, HEIGHT, GAP);
    assertEquals(4, four.columns());
    assertEquals(86, four.tileWidth());
    assertEquals(4, TileGrid.fit(332, MIN_WIDTH, HEIGHT, GAP).columns());
    assertEquals(3, TileGrid.fit(331, MIN_WIDTH, HEIGHT, GAP).columns());
    assertEquals(2, TileGrid.fit(196, MIN_WIDTH, HEIGHT, GAP).columns());
  }

  @Test
  void keepsOneColumnWhenEvenOneTileDoesNotFit() {
    TileGrid narrow = TileGrid.fit(50, MIN_WIDTH, HEIGHT, GAP);
    assertEquals(1, narrow.columns());
    assertEquals(50, narrow.tileWidth());
    assertEquals(1, TileGrid.fit(0, MIN_WIDTH, HEIGHT, GAP).tileWidth());
  }

  @Test
  void placesTilesRowByRow() {
    TileGrid grid = new TileGrid(3, 80, HEIGHT, GAP);
    assertEquals(0, grid.tileLeft(0));
    assertEquals(168, grid.tileLeft(2));
    assertEquals(0, grid.tileLeft(3));
    assertEquals(44, grid.tileTop(3));
    assertEquals(0, grid.contentHeight(0));
    assertEquals(44, grid.contentHeight(3));
    assertEquals(88, grid.contentHeight(4));
  }

  @Test
  void findsTheTileAtAPointButNotInGapsOrPastTheEnd() {
    TileGrid grid = new TileGrid(3, 80, HEIGHT, GAP);
    assertEquals(0, grid.indexAt(0, 0, 5));
    assertEquals(0, grid.indexAt(79, 39, 5));
    assertEquals(TileGrid.NONE, grid.indexAt(81, 10, 5), "gap between columns");
    assertEquals(TileGrid.NONE, grid.indexAt(10, 41, 5), "gap between rows");
    assertEquals(1, grid.indexAt(84, 0, 5));
    assertEquals(4, grid.indexAt(84, 44, 5));
    assertEquals(TileGrid.NONE, grid.indexAt(168, 44, 5), "past the last tile");
    assertEquals(TileGrid.NONE, grid.indexAt(252, 0, 5), "right of the grid");
    assertEquals(TileGrid.NONE, grid.indexAt(-1, 0, 5));
    assertEquals(TileGrid.NONE, grid.indexAt(0, -1, 5));
  }

  @Test
  void showsOnlyTheRowsInView() {
    TileGrid grid = new TileGrid(3, 80, HEIGHT, GAP);
    assertEquals(0, grid.firstVisible(0));
    assertEquals(6, grid.endVisible(0, 88, 200), "two whole rows");
    assertEquals(9, grid.endVisible(0, 89, 200), "a pixel of the third row");
    assertEquals(3, grid.firstVisible(44));
    assertEquals(3, grid.firstVisible(87));
    assertEquals(5, grid.endVisible(44, 1000, 5), "never past the last tile");
    assertEquals(0, grid.endVisible(0, 0, 5));
  }
}
