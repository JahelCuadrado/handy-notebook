package com.einsteinmods.notebook.core;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A place of the Coordinates section: a name, a block position, the dimension it is in (its id,
 * such as {@code minecraft:the_nether}; a modded one is kept as is), and optionally an icon (an
 * item id, empty for none) and a colour. Its {@link #id} never changes, so cards link to it by id
 * ({@link Card#place}). Built cleaned ({@link NotebookLimits}): coordinates within the world
 * border, an unreadable dimension becomes the overworld and an unreadable id a new one.
 */
public record Place(
    String id,
    String name,
    int x,
    int y,
    int z,
    String dimension,
    String icon,
    @Nullable Dye color) {
  public static final String OVERWORLD = "minecraft:overworld";
  public static final String NETHER = "minecraft:the_nether";
  public static final String END = "minecraft:the_end";

  public Place {
    id = NotebookLimits.placeId(id);
    if (id.isEmpty()) {
      id = newId();
    }
    name = NotebookLimits.title(name);
    x = NotebookLimits.coordinate(x);
    y = NotebookLimits.coordinate(y);
    z = NotebookLimits.coordinate(z);
    dimension = NotebookLimits.dimensionId(dimension);
    if (dimension.isEmpty()) {
      dimension = OVERWORLD;
    }
    icon = NotebookLimits.itemId(icon);
  }

  /** A new, practically unique id (a random UUID, lower case). */
  public static String newId() {
    return UUID.randomUUID().toString();
  }

  public Place withId(String newId) {
    return new Place(newId, name, x, y, z, dimension, icon, color);
  }
}
