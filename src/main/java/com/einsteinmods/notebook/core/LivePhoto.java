package com.einsteinmods.notebook.core;

import java.util.UUID;

/**
 * A picture of a shared album ({@link LiveKind#PHOTOS}), without the picture itself: that is a file
 * of its own on the server, asked for by id ({@link LiveRequest.GetPhoto}).
 *
 * @param id made by the server
 * @param authorId who added it, as the server knows them
 * @param author their name then
 * @param taken when, in milliseconds since 1970
 */
public record LivePhoto(String id, UUID authorId, String author, long taken) {
  public LivePhoto {
    author = NotebookLimits.title(author);
    taken = Math.clamp(taken, 0, MAX_TAKEN);
  }

  /** The year 5138: a JSON number carries it exactly, and every date can be shown. */
  static final long MAX_TAKEN = 100_000_000_000_000L;
}
