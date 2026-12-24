package com.einsteinmods.notebook.core;

import org.jspecify.annotations.Nullable;

/** What people share in real time: a board of cards, a list of places or an album. */
public enum LiveKind {
  BOARD("board"),
  PLACES("places"),
  PHOTOS("photos");

  private static final LiveKind[] ALL = values();

  private final String id;

  LiveKind(String id) {
    this.id = id;
  }

  /** Its name on the wire and on disk. */
  public String id() {
    return id;
  }

  /** The kind called {@code id}: a board when it has no name, null for one not known here. */
  static @Nullable LiveKind fromId(String id) {
    if (id.isEmpty()) {
      return BOARD;
    }
    for (LiveKind kind : ALL) {
      if (kind.id.equals(id)) {
        return kind;
      }
    }
    return null;
  }
}
