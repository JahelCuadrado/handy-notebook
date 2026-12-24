package com.einsteinmods.notebook.core;

import java.util.List;
import java.util.Locale;

/**
 * The icon picker's search: items by name (as the player reads it) and id, matched by a typed piece
 * of either, ignoring case. Built once when the picker opens; each keystroke is one pass of {@code
 * contains} over the prepared lower-case strings, writing the matches into a reused array.
 */
public final class IconSearch {
  private final String[] names;
  private final String[] ids;

  /**
   * @param names each item's displayed name
   * @param ids each item's id, in the same order
   */
  public IconSearch(List<String> names, List<String> ids) {
    if (names.size() != ids.size()) {
      throw new IllegalArgumentException(names.size() + " names for " + ids.size() + " ids");
    }
    this.names = new String[names.size()];
    this.ids = new String[ids.size()];
    for (int index = 0; index < this.names.length; index++) {
      this.names[index] = names.get(index).toLowerCase(Locale.ROOT);
      this.ids[index] = ids.get(index).toLowerCase(Locale.ROOT);
    }
  }

  public int size() {
    return names.length;
  }

  /**
   * Writes the indices of the items matching {@code query} into {@code matches} (at least {@link
   * #size} long), in their original order: all of them for a blank query.
   *
   * @return how many matched
   */
  public int filter(String query, int[] matches) {
    String piece = query.strip().toLowerCase(Locale.ROOT);
    int count = 0;
    for (int index = 0; index < names.length; index++) {
      if (piece.isEmpty() || names[index].contains(piece) || ids[index].contains(piece)) {
        matches[count++] = index;
      }
    }
    return count;
  }
}
