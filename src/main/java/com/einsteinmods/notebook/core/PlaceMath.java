package com.einsteinmods.notebook.core;

import org.jspecify.annotations.Nullable;

/**
 * Coordinate maths of the Coordinates section: the Nether/Overworld equivalent of a position (one
 * Nether block is eight Overworld blocks, as vanilla's {@code DimensionType#getTeleportationScale}
 * between the two), and the distance and direction from the player to a place. Pure and
 * allocation-free.
 */
public final class PlaceMath {
  /** Overworld blocks per Nether block, horizontally (Y is the same in both). */
  public static final int NETHER_SCALE = 8;

  /**
   * The world's horizontal block range, as vanilla's {@code Level#isInWorldBoundsHorizontal} checks
   * it: {@code -30000000 <= x, z < 30000000}.
   */
  public static final int WORLD_MIN = -30_000_000;

  public static final int WORLD_MAX = 29_999_999;

  private static final int DIRECTIONS = 8;
  private static final double EIGHTH_TURN = Math.PI / 4;
  private static final Compass[] COMPASS = Compass.values();

  private PlaceMath() {}

  /**
   * The dimension a place has an equivalent in: the Nether for the Overworld and back; null for any
   * other (the End, modded ones).
   */
  public static @Nullable String counterpart(String dimension) {
    return switch (dimension) {
      case Place.OVERWORLD -> Place.NETHER;
      case Place.NETHER -> Place.OVERWORLD;
      default -> null;
    };
  }

  /**
   * An X or Z coordinate of {@code dimension} in its {@link #counterpart}: Overworld to Nether
   * divides by 8 rounding down (block -1 is in Nether block -1, as -0.125 floors to -1), Nether to
   * Overworld multiplies by 8, kept within the world ({@link #WORLD_MIN} to {@link #WORLD_MAX}), so
   * a spot outside the world is never shown. Any other dimension keeps the coordinate.
   */
  public static int equivalent(String dimension, int horizontal) {
    return switch (dimension) {
      case Place.OVERWORLD ->
          Math.clamp(Math.floorDiv(horizontal, NETHER_SCALE), WORLD_MIN, WORLD_MAX);
      case Place.NETHER -> Math.clamp((long) horizontal * NETHER_SCALE, WORLD_MIN, WORLD_MAX);
      default -> horizontal;
    };
  }

  /**
   * Whether a distance to a place means something: only when the player (in {@code
   * playerDimension}, empty without a player) is in the place's dimension.
   */
  public static boolean showsDistance(String playerDimension, String placeDimension) {
    return !playerDimension.isEmpty() && playerDimension.equals(placeDimension);
  }

  /** Horizontal (X/Z) distance between two block positions, rounded to whole blocks. */
  public static long distance(int fromX, int fromZ, int toX, int toZ) {
    double dx = (double) toX - fromX;
    double dz = (double) toZ - fromZ;
    return Math.round(Math.sqrt(dx * dx + dz * dz));
  }

  /**
   * Which of eight directions {@code to} lies in seen from {@code from} (sectors of 45° centred on
   * each direction; north is -Z, east +X), or null when both are the same column.
   */
  public static @Nullable Compass direction(int fromX, int fromZ, int toX, int toZ) {
    double dx = (double) toX - fromX;
    double dz = (double) toZ - fromZ;
    if (dx == 0 && dz == 0) {
      return null;
    }
    // 0 towards north (-Z), growing clockwise towards east (+X).
    double angle = Math.atan2(dx, -dz);
    return COMPASS[Math.floorMod(Math.round(angle / EIGHTH_TURN), DIRECTIONS)];
  }
}
