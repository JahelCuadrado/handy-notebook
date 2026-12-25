package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Compass;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.PlaceMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Where the player stands, for the distances the notebook shows: read once per frame while the
 * notebook is open ({@link #update}), and a {@link #stamp} that changes only when the block column
 * (X/Z) or the dimension does: distances and directions are horizontal, so climbing or falling
 * remakes nothing. Views keep each distance text with the stamp it was made for and remake it only
 * when the stamp moved on, so a still player costs no text building at all.
 *
 * <p>Cost per frame: four field reads and four comparisons ({@code Entity#blockPosition} returns a
 * cached field), no allocation. Nothing runs while the notebook is closed.
 */
final class PlayerSpot {
  /** Farther places are rare enough to have their distance cut. */
  private static final long WIDE_DISTANCE = 99_999;

  private @Nullable ResourceKey<Level> dimensionKey;
  private String dimension = "";
  private boolean present;
  private int x;
  private int y;
  private int z;
  private int stamp;

  /**
   * Reads the player's block position and dimension; moves the stamp on when X, Z or the dimension
   * changed (Y is kept up to date for "My position" but never moves the stamp).
   */
  void update() {
    LocalPlayer player = Minecraft.getInstance().player;
    if (player == null) {
      if (present) {
        present = false;
        stamp++;
      }
      return;
    }
    BlockPos position = player.blockPosition();
    ResourceKey<Level> key = player.level().dimension();
    y = position.getY();
    if (present && key == dimensionKey && position.getX() == x && position.getZ() == z) {
      return;
    }
    if (key != dimensionKey) {
      dimensionKey = key;
      dimension = key.identifier().toString();
    }
    x = position.getX();
    z = position.getZ();
    present = true;
    stamp++;
  }

  /** Moves the stamp on as if the player had moved: every distance is remade (GameTest). */
  void forget() {
    stamp++;
  }

  /** Changes whenever the position or dimension read by {@link #update} changes. */
  int stamp() {
    return stamp;
  }

  boolean present() {
    return present;
  }

  int x() {
    return x;
  }

  int y() {
    return y;
  }

  int z() {
    return z;
  }

  /** The player's dimension id ({@code minecraft:overworld}), empty without a player. */
  String dimension() {
    return dimension;
  }

  /** The dimension the player is in now, empty when there is no player. */
  String dimensionNow() {
    return present ? dimension : "";
  }

  /** Whether the player is in the place's dimension (only then a distance means something). */
  boolean sameDimension(Place place) {
    return present && PlaceMath.showsDistance(dimension, place.dimension());
  }

  /**
   * The width of the longest {@link #distanceTo} up to {@link #WIDE_DISTANCE} blocks, in the
   * player's language. Builds text: for layouts, never per frame.
   */
  static int widestDistance(Font font) {
    int widest = 0;
    for (Compass direction : Compass.values()) {
      widest = Math.max(widest, font.width(distance(WIDE_DISTANCE, direction)));
    }
    return widest;
  }

  private static Component distance(long blocks, Compass direction) {
    return Component.translatable(
        blocks == 1 ? "notebook.place.distance.one" : "notebook.place.distance.many",
        blocks,
        Component.translatable("notebook.direction." + direction.id()));
  }

  /**
   * "120 blocks · South" (or "You are here") from the player to a place in the same dimension; null
   * in another dimension. Builds text: call only when {@link #stamp} changed.
   */
  @Nullable Component distanceTo(Place place) {
    if (!sameDimension(place)) {
      return null;
    }
    Compass direction = PlaceMath.direction(x, z, place.x(), place.z());
    long blocks = PlaceMath.distance(x, z, place.x(), place.z());
    if (direction == null) {
      return Component.translatable("notebook.place.here");
    }
    return distance(blocks, direction);
  }
}
