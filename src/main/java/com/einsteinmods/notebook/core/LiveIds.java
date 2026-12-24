package com.einsteinmods.notebook.core;

import java.util.concurrent.ThreadLocalRandom;

/**
 * The ids of a live board's columns and cards (the private notebook has none: there a card is found
 * by its place). An id never changes while its item exists, so two players' changes always mean the
 * same card, wherever others moved it. Whoever adds an item makes its id; the server refuses one
 * already taken.
 */
public final class LiveIds {
  /** 64 random bits in hexadecimal: no two of a board's few hundred items meet by chance. */
  private static final int DIGITS = 16;

  private static final String FORMAT = "%0" + DIGITS + "x";

  /** No item: "at the end" where a change names the item to go before. */
  public static final String NONE = "";

  private LiveIds() {}

  public static String newId() {
    return FORMAT.formatted(ThreadLocalRandom.current().nextLong());
  }

  /** An id read from outside, or {@link #NONE} when it is not one ({@code a-z 0-9 -}, short). */
  static String clean(String raw) {
    return NotebookLimits.placeId(raw);
  }
}
