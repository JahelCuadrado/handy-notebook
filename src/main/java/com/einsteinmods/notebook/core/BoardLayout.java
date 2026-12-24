package com.einsteinmods.notebook.core;

/**
 * Where a board's columns and cards sit, computed once per change (never per frame) from the cards'
 * heights. Coordinates are content pixels: columns from x 0, left to right, each {@code
 * columnWidth} wide with {@code columnGap} between them; each column's cards from y 0, top to
 * bottom, with {@code cardGap} between them. The screen adds its scroll offsets.
 *
 * <p>Hit tests answer what is under a point and where a dragged item would land (a gap, as in
 * {@link Board}'s moves), by binary search, so even a 500-card column costs a few steps.
 */
public final class BoardLayout {
  /** Returned by hit tests when nothing is there. */
  public static final int NONE = -1;

  private final int columnWidth;
  private final int columnGap;
  private final int[][] cardTops;
  private final int[][] cardHeights;
  private final int[] contentHeights;

  private BoardLayout(int columnWidth, int columnGap, int[][] cardTops, int[][] cardHeights) {
    this.columnWidth = columnWidth;
    this.columnGap = columnGap;
    this.cardTops = cardTops;
    this.cardHeights = cardHeights;
    this.contentHeights = new int[cardHeights.length];
    for (int column = 0; column < cardHeights.length; column++) {
      int count = cardHeights[column].length;
      contentHeights[column] =
          count == 0 ? 0 : cardTops[column][count - 1] + cardHeights[column][count - 1];
    }
  }

  /**
   * @param cardHeights each column's card heights, top to bottom (copied)
   */
  public static BoardLayout of(int[][] cardHeights, int columnWidth, int columnGap, int cardGap) {
    int[][] heights = new int[cardHeights.length][];
    int[][] tops = new int[cardHeights.length][];
    for (int column = 0; column < cardHeights.length; column++) {
      heights[column] = cardHeights[column].clone();
      tops[column] = new int[heights[column].length];
      int y = 0;
      for (int card = 0; card < heights[column].length; card++) {
        tops[column][card] = y;
        y += heights[column][card] + cardGap;
      }
    }
    return new BoardLayout(columnWidth, columnGap, tops, heights);
  }

  public int columnCount() {
    return cardHeights.length;
  }

  public int columnWidth() {
    return columnWidth;
  }

  public int columnX(int column) {
    return column * (columnWidth + columnGap);
  }

  /** Width of all columns side by side; 0 without columns. */
  public int contentWidth() {
    return cardHeights.length == 0 ? 0 : columnX(cardHeights.length) - columnGap;
  }

  public int cardCount(int column) {
    return cardHeights[column].length;
  }

  public int cardTop(int column, int card) {
    return cardTops[column][card];
  }

  public int cardHeight(int column, int card) {
    return cardHeights[column][card];
  }

  /** Height of a column's cards stacked; 0 when it has none. */
  public int columnContentHeight(int column) {
    return contentHeights[column];
  }

  /** The column at content x, or {@link #NONE} in a gap or outside. */
  public int columnAt(int x) {
    if (x < 0) {
      return NONE;
    }
    int column = x / (columnWidth + columnGap);
    return column < cardHeights.length && x - columnX(column) < columnWidth ? column : NONE;
  }

  /** The column at content x, or left of it in a gap; {@link #NONE} outside the board. */
  public int strideAt(int x) {
    return x < 0 || x >= contentWidth() ? NONE : x / (columnWidth + columnGap);
  }

  /** The gap (0 to the column count) nearest to content x, by column midpoints. */
  public int columnGapAt(int x) {
    int stride = columnWidth + columnGap;
    int gap = Math.floorDiv(x + stride - columnWidth / 2, stride);
    return Math.clamp(gap, 0, cardHeights.length);
  }

  /** The card of {@code column} at content y, or {@link #NONE} in a gap or outside. */
  public int cardAt(int column, int y) {
    int card = firstCardEndingAfter(column, y);
    return card < cardHeights[column].length && cardTops[column][card] <= y ? card : NONE;
  }

  /** The gap (0 to the card count) of {@code column} nearest to content y, by card midpoints. */
  public int cardGapAt(int column, int y) {
    int[] tops = cardTops[column];
    int[] heights = cardHeights[column];
    int low = 0;
    int high = tops.length;
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (tops[middle] + heights[middle] / 2 < y) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }

  /**
   * The first card of {@code column} whose bottom is below content y (the first one to draw when
   * the view starts at y); the card count when none is.
   */
  public int firstCardEndingAfter(int column, int y) {
    int[] tops = cardTops[column];
    int[] heights = cardHeights[column];
    int low = 0;
    int high = tops.length;
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (tops[middle] + heights[middle] <= y) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }
}
