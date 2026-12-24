package com.einsteinmods.notebook.core;

/**
 * Tiles of equal size laid left to right, then top to bottom, with a gap between them; positions
 * are relative to the grid's top left corner, before scrolling.
 *
 * @param columns tiles per row, at least 1
 * @param tileWidth width of a tile
 * @param tileHeight height of a tile
 * @param gap space between two tiles, across and down
 */
public record TileGrid(int columns, int tileWidth, int tileHeight, int gap) {
  /** Answer of {@link #indexAt} for a point on no tile. */
  public static final int NONE = -1;

  /**
   * As many columns as fit tiles of at least {@code minTileWidth} into {@code width} (one at
   * least), the tiles widened to fill the row.
   */
  public static TileGrid fit(int width, int minTileWidth, int tileHeight, int gap) {
    int columns = Math.max(1, (width + gap) / (minTileWidth + gap));
    int tileWidth = Math.max(1, (width - gap * (columns - 1)) / columns);
    return new TileGrid(columns, tileWidth, tileHeight, gap);
  }

  public int rowStride() {
    return tileHeight + gap;
  }

  private int columnStride() {
    return tileWidth + gap;
  }

  /** Height of {@code count} tiles' rows, each with the gap under it (as a list of rows). */
  public int contentHeight(int count) {
    return (count + columns - 1) / columns * rowStride();
  }

  public int tileLeft(int index) {
    return index % columns * columnStride();
  }

  public int tileTop(int index) {
    return index / columns * rowStride();
  }

  /** The tile at a point, or {@link #NONE} in a gap, past the last tile or outside the grid. */
  public int indexAt(int x, int y, int count) {
    if (x < 0 || y < 0) {
      return NONE;
    }
    int column = x / columnStride();
    if (column >= columns || x % columnStride() >= tileWidth || y % rowStride() >= tileHeight) {
      return NONE;
    }
    int index = y / rowStride() * columns + column;
    return index < count ? index : NONE;
  }

  /** The first tile of the first row that a view scrolled down by {@code scroll} shows. */
  public int firstVisible(int scroll) {
    return Math.max(0, scroll) / rowStride() * columns;
  }

  /**
   * One past the last tile that a view {@code viewHeight} tall, scrolled by {@code scroll}, shows.
   */
  public int endVisible(int scroll, int viewHeight, int count) {
    if (viewHeight <= 0) {
      return Math.min(count, firstVisible(scroll));
    }
    int lastRow = (Math.max(0, scroll) + viewHeight - 1) / rowStride();
    return (int) Math.min(count, (long) (lastRow + 1) * columns);
  }
}
