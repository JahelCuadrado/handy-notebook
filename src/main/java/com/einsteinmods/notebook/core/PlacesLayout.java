package com.einsteinmods.notebook.core;

/** How the Coordinates section shows the places: one row each, or a grid of tiles. */
public enum PlacesLayout {
  LIST("list"),
  GRID("grid");

  private final String id;

  PlacesLayout(String id) {
    this.id = id;
  }

  /** The name stored in the settings file. */
  public String id() {
    return id;
  }

  /** The layout stored as {@code id}, or {@link #LIST} for anything else. */
  public static PlacesLayout byId(String id) {
    for (PlacesLayout layout : values()) {
      if (layout.id.equals(id)) {
        return layout;
      }
    }
    return LIST;
  }
}
