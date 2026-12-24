package com.einsteinmods.notebook.core;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Why the server (or the board itself) did not take a request. */
public enum LiveRefusal {
  /** The card, column or board is no longer there (someone deleted it meanwhile). */
  GONE,
  /** The board has its most cards or columns, or the server or owner its most live boards. */
  FULL,
  /** The board would pass {@link NotebookLimits#MAX_LIVE_BOARD_BYTES}. */
  TOO_BIG,
  /** This player may not do that on this board. */
  NOT_ALLOWED,
  /** Someone else is editing the card (or one of the column's cards). */
  LOCKED,
  /** The owner is taking the board back right now. */
  STOPPING,
  /** Too many requests in a short time. */
  TOO_FAST,
  /** The request makes no sense (an id already taken, a player who is not online). */
  INVALID,
  /** The server cannot keep live boards now (their file could not be read or written). */
  UNAVAILABLE;

  private static final LiveRefusal[] ALL = values();

  private final String id = name().toLowerCase(Locale.ROOT);

  /** The sent name; also the end of its message's translation key. */
  public String id() {
    return id;
  }

  static @Nullable LiveRefusal fromId(String id) {
    for (LiveRefusal refusal : ALL) {
      if (refusal.id.equals(id)) {
        return refusal;
      }
    }
    return null;
  }
}
