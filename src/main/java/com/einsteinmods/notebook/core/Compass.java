package com.einsteinmods.notebook.core;

/**
 * The eight directions a place can lie in, clockwise from north. Minecraft's axes: north is -Z,
 * east is +X. {@link #id} names the translation key.
 */
public enum Compass {
  NORTH("north"),
  NORTH_EAST("north_east"),
  EAST("east"),
  SOUTH_EAST("south_east"),
  SOUTH("south"),
  SOUTH_WEST("south_west"),
  WEST("west"),
  NORTH_WEST("north_west");

  private final String id;

  Compass(String id) {
    this.id = id;
  }

  public String id() {
    return id;
  }
}
