package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;

/**
 * A named board, with an icon if it has one (an item id, empty for none): columns left to right,
 * each with its cards. Immutable: every change returns a new board. Adding beyond {@link
 * NotebookLimits} returns this board unchanged; a bad index throws.
 *
 * <p>Moves take a <em>gap</em>, the slot between items as the player sees them before the move: 0
 * is before the first item, {@code size} after the last. Dropping an item on either gap next to
 * itself leaves it where it was.
 */
public record Board(String title, String icon, List<Column> columns) {
  public Board {
    title = NotebookLimits.title(title);
    icon = NotebookLimits.itemId(icon);
    columns = List.copyOf(columns);
  }

  /** A board without an icon. */
  public Board(String title, List<Column> columns) {
    this(title, "", columns);
  }

  public static Board named(String title) {
    return new Board(title, List.of());
  }

  /** The same columns under another name and icon (an item id, empty for none). */
  public Board withLook(String newTitle, String newIcon) {
    return new Board(newTitle, newIcon, columns);
  }

  public int cardCount() {
    int count = 0;
    for (Column column : columns) {
      count += column.cards().size();
    }
    return count;
  }

  public boolean canAddColumn() {
    return columns.size() < NotebookLimits.MAX_COLUMNS_PER_BOARD;
  }

  public boolean canAddCard() {
    return cardCount() < NotebookLimits.MAX_CARDS_PER_BOARD;
  }

  public Board withColumnAdded(String columnTitle) {
    if (!canAddColumn()) {
      return this;
    }
    List<Column> next = new ArrayList<>(columns);
    next.add(Column.named(columnTitle));
    return new Board(title, icon, next);
  }

  public Board withColumnRenamed(int column, String columnTitle) {
    return withColumn(column, new Column(columnTitle, columns.get(column).cards()));
  }

  public Board withColumnRemoved(int column) {
    List<Column> next = new ArrayList<>(columns);
    next.remove(column);
    return new Board(title, icon, next);
  }

  /** Moves a column to {@code gap} (0 to the column count, see the class notes). */
  public Board withColumnMoved(int from, int gap) {
    return new Board(title, icon, moved(columns, from, gap));
  }

  public Board withCardAdded(int column, Card card) {
    if (!canAddCard()) {
      return this;
    }
    List<Card> cards = new ArrayList<>(columns.get(column).cards());
    cards.add(card);
    return withCards(column, cards);
  }

  public Board withCardReplaced(int column, int index, Card card) {
    List<Card> cards = new ArrayList<>(columns.get(column).cards());
    cards.set(index, card);
    return withCards(column, cards);
  }

  public Board withCardRemoved(int column, int index) {
    List<Card> cards = new ArrayList<>(columns.get(column).cards());
    cards.remove(index);
    return withCards(column, cards);
  }

  /**
   * Moves a card to {@code gap} of column {@code toColumn} (0 to that column's card count, see the
   * class notes); within one column this reorders it.
   */
  public Board withCardMoved(int fromColumn, int fromIndex, int toColumn, int gap) {
    if (fromColumn == toColumn) {
      return withCards(fromColumn, moved(columns.get(fromColumn).cards(), fromIndex, gap));
    }
    List<Card> source = new ArrayList<>(columns.get(fromColumn).cards());
    List<Card> target = new ArrayList<>(columns.get(toColumn).cards());
    if (gap < 0 || gap > target.size()) {
      throw new IndexOutOfBoundsException("gap " + gap + " of " + target.size() + " cards");
    }
    target.add(gap, source.remove(fromIndex));
    List<Column> next = new ArrayList<>(columns);
    next.set(fromColumn, new Column(columns.get(fromColumn).title(), source));
    next.set(toColumn, new Column(columns.get(toColumn).title(), target));
    return new Board(title, icon, next);
  }

  private Board withCards(int column, List<Card> cards) {
    return withColumn(column, new Column(columns.get(column).title(), cards));
  }

  private Board withColumn(int column, Column replacement) {
    List<Column> next = new ArrayList<>(columns);
    next.set(column, replacement);
    return new Board(title, icon, next);
  }

  /** {@code items} with the one at {@code from} moved to {@code gap} (the class notes' gaps). */
  private static <T> List<T> moved(List<T> items, int from, int gap) {
    if (gap < 0 || gap > items.size()) {
      throw new IndexOutOfBoundsException("gap " + gap + " of " + items.size() + " items");
    }
    List<T> next = new ArrayList<>(items);
    T item = next.remove(from);
    next.add(gap > from ? gap - 1 : gap, item);
    return next;
  }
}
