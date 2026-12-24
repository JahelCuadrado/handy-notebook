package com.einsteinmods.notebook.core;

/**
 * How the server answers a player about their own notebook. Travels as its ordinal: only append.
 */
public enum OwnNotebookStatus {
  /** Asked for: not readable now, and not to be saved over. Also any answer not known here. */
  UNREADABLE,
  /** Asked for: here it is. */
  FOUND,
  /** Asked for: this player has none in this world yet. */
  NONE,
  /** Asked for: it was damaged; the server set it aside, and this player has none now. */
  RECOVERED,
  /** Sent: it is on the server's disk. */
  STORED,
  /** Sent: it was not saved. */
  NOT_STORED;

  private static final OwnNotebookStatus[] VALUES = values();

  public static OwnNotebookStatus byNumber(int number) {
    return number < 0 || number >= VALUES.length ? UNREADABLE : VALUES[number];
  }
}
