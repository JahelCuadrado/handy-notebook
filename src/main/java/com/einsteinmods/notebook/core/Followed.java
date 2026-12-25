package com.einsteinmods.notebook.core;

import org.jspecify.annotations.Nullable;

/**
 * What is known of something shared that a player pinned: a card with the place it links to, or a
 * place alone.
 */
public record Followed(@Nullable Card card, @Nullable Place place) {
  /** Deleted, or no longer shared with the player. */
  public static final Followed GONE = new Followed(null, null);

  public boolean gone() {
    return card == null && place == null;
  }
}
