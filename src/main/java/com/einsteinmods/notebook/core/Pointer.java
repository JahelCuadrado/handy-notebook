package com.einsteinmods.notebook.core;

import org.jspecify.annotations.Nullable;

/**
 * Where a player's mouse is on a live board, told by what is under it and not by the screen: other
 * windows are bigger, scrolled elsewhere, or draw a card taller.
 *
 * @param column the column's id, {@link LiveIds#NONE} when the mouse is off the board
 * @param card the card it is on (or just above), {@link LiveIds#NONE} for none
 * @param header whether it is on the column's header instead of its cards
 * @param x pixels from the column's left edge
 * @param y pixels from the header's top, the card's top or, without a card, the end of the cards
 */
public record Pointer(String column, String card, boolean header, int x, int y) {
  /** The mouse is not on the board. */
  public static final Pointer AWAY = new Pointer(LiveIds.NONE, LiveIds.NONE, false, 0, 0);

  /** More than any window is wide or high, in GUI pixels. */
  static final int MAX_OFFSET = 8192;

  public Pointer {
    x = Math.clamp(x, 0, MAX_OFFSET);
    y = Math.clamp(y, 0, MAX_OFFSET);
  }

  /**
   * A place of a board as laid out on one screen.
   *
   * @param column the column's index
   * @param x content pixels ({@link BoardLayout}) from the first column's left
   * @param y content pixels from the top of the column's cards, or of its header
   */
  public record Target(int column, boolean header, int x, int y) {}

  public boolean away() {
    return column.isEmpty();
  }

  /**
   * What is at a place of the board; {@link #AWAY} right or left of every column.
   *
   * @param layout the layout of {@code content}
   * @param y from the top of the header, or of the column's cards (its scroll added)
   */
  public static Pointer at(LiveContent content, BoardLayout layout, boolean header, int x, int y) {
    int column = layout.strideAt(x);
    if (column == BoardLayout.NONE) {
      return AWAY;
    }
    LiveColumn under = content.columns().get(column);
    int columnX = x - layout.columnX(column);
    if (header) {
      return new Pointer(under.id(), LiveIds.NONE, true, columnX, y);
    }
    int card = layout.firstCardEndingAfter(column, y);
    return card < layout.cardCount(column)
        ? new Pointer(
            under.id(),
            under.cards().get(card).id(),
            false,
            columnX,
            y - layout.cardTop(column, card))
        : new Pointer(
            under.id(), LiveIds.NONE, false, columnX, y - layout.columnContentHeight(column));
  }

  /** Where this is on another screen, or null when it is away or what it was on is gone. */
  public @Nullable Target on(LiveContent content, BoardLayout layout) {
    if (away()) {
      return null;
    }
    if (!card.isEmpty()) {
      LiveContent.Spot spot = content.find(card);
      if (spot == null) {
        return null;
      }
      int within = Math.min(y, layout.cardHeight(spot.column(), spot.card()) - 1);
      return new Target(
          spot.column(),
          false,
          layout.columnX(spot.column()) + x,
          layout.cardTop(spot.column(), spot.card()) + within);
    }
    int index = content.columnIndex(column);
    if (index < 0) {
      return null;
    }
    return new Target(
        index,
        header,
        layout.columnX(index) + x,
        header ? y : layout.columnContentHeight(index) + y);
  }
}
