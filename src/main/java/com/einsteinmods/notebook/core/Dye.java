package com.einsteinmods.notebook.core;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The 16 dye colours a card or a sticky note can have, in vanilla's order. Stored by {@link #id()},
 * the same name vanilla's {@code DyeColor} serializes ("red", "light_blue"), so the client maps
 * them to vanilla's colours by name.
 */
public enum Dye {
  WHITE,
  ORANGE,
  MAGENTA,
  LIGHT_BLUE,
  YELLOW,
  LIME,
  PINK,
  GRAY,
  LIGHT_GRAY,
  CYAN,
  PURPLE,
  BLUE,
  BROWN,
  GREEN,
  RED,
  BLACK;

  private static final Dye[] ALL = values();

  private final String id = name().toLowerCase(Locale.ROOT);

  /** The stored name, e.g. {@code light_blue}. */
  public String id() {
    return id;
  }

  /** The dye stored as {@code id}, or null for anything else (no colour). */
  public static @Nullable Dye fromId(String id) {
    for (Dye dye : ALL) {
      if (dye.id.equals(id)) {
        return dye;
      }
    }
    return null;
  }
}
