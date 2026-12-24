package com.einsteinmods.notebook.core;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Where the player stood at one moment, to save it as a place without asking anything.
 *
 * @param dimension the dimension's id
 * @param name what to call the place: its biome, in the player's language
 */
public record Spot(int x, int y, int z, String dimension, String name) {
  private static final int FIRST_REPEAT = 2;

  /** The place already saved at this very block, or null. */
  public @Nullable Place savedIn(List<Place> places) {
    for (Place place : places) {
      if (place.x() == x
          && place.y() == y
          && place.z() == z
          && place.dimension().equals(dimension)) {
        return place;
      }
    }
    return null;
  }

  /** A new place here, with a number after its name if one of {@code places} has it already. */
  public Place toPlace(List<Place> places) {
    return new Place(Place.newId(), freeName(places), x, y, z, dimension, "", null);
  }

  private String freeName(List<Place> places) {
    String base = NotebookLimits.title(name);
    String free = base;
    for (int number = FIRST_REPEAT; isTaken(free, places); number++) {
      String ending = " " + number;
      free = NotebookLimits.cut(base, NotebookLimits.MAX_TITLE_LENGTH - ending.length()) + ending;
    }
    return free;
  }

  private static boolean isTaken(String name, List<Place> places) {
    for (Place place : places) {
      if (place.name().equals(name)) {
        return true;
      }
    }
    return false;
  }
}
