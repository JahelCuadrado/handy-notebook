package com.einsteinmods.notebook.core;

/** How the notebook looks: an open book, the same book with dark pages, or vanilla's menus. */
public enum Look {
  BOOK("book"),
  DARK_BOOK("dark_book"),
  PLAIN("plain");

  private final String id;

  Look(String id) {
    this.id = id;
  }

  /** The name stored in the settings file. */
  public String id() {
    return id;
  }

  /** The look its button changes to from this one. */
  public Look next() {
    return switch (this) {
      case BOOK -> DARK_BOOK;
      case DARK_BOOK -> PLAIN;
      case PLAIN -> BOOK;
    };
  }

  /** The look stored as {@code id}, or {@link #BOOK} for anything else. */
  public static Look byId(String id) {
    for (Look look : values()) {
      if (look.id.equals(id)) {
        return look;
      }
    }
    return BOOK;
  }
}
