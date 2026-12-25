package com.einsteinmods.notebook.core;

/**
 * Something followed by its id: a card of a live board, a place of a shared list, or one of the
 * player's own places. Ids are cleaned ({@link NotebookLimits#placeId}): one that does not read is
 * empty and finds nothing.
 *
 * @param board the live board's or list's id, empty for the player's own places
 */
public record ItemRef(String board, String item) {
  public ItemRef {
    board = LiveIds.clean(board);
    item = LiveIds.clean(item);
  }

  /** One of the player's own places. */
  public static ItemRef ownPlace(String place) {
    return new ItemRef(LiveIds.NONE, place);
  }

  /** Whether the server has it, not the player's notebook. */
  public boolean live() {
    return !board.isEmpty();
  }
}
