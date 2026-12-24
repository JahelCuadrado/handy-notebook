package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.PlaceMath;
import java.util.Objects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.CommonColors;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * How the notebook's stored colours, icons and places look in game: a {@link Dye} as vanilla's dye
 * colour and name, an item id as the item it names, a place's coordinates, dimension and
 * Nether/Overworld equivalent as text. Called when something is laid out, never per frame.
 */
final class Looks {
  /** Vanilla's colour of each dye (opaque ARGB), by {@link Dye#ordinal}. */
  private static final int[] DYE_COLORS = dyeColors();

  /** Text on a note darker than this (0 to 255) is drawn white, else black. */
  private static final int DARK_LUMA = 110;

  private static final int DARK_TEXT = 0xFF202020;
  private static final int LIGHT_TEXT = 0xFFFFFFFF;
  private static final int RED_WEIGHT = 299;
  private static final int GREEN_WEIGHT = 587;
  private static final int BLUE_WEIGHT = 114;
  private static final int WEIGHT_TOTAL = 1000;
  private static final int BYTE = 0xFF;
  private static final int RED_SHIFT = 16;
  private static final int GREEN_SHIFT = 8;
  private static final String COORDINATE_SEPARATOR = ", ";

  private Looks() {}

  private static int[] dyeColors() {
    Dye[] dyes = Dye.values();
    int[] colors = new int[dyes.length];
    for (Dye dye : dyes) {
      // Every Dye is named like a vanilla DyeColor (checked by the client GameTest); White is only
      // the fallback byName asks for.
      colors[dye.ordinal()] =
          CommonColors.TEXTURE_TINT_COLORS.pick(
              Objects.requireNonNull(DyeColor.byName(dye.id(), DyeColor.WHITE)));
    }
    return colors;
  }

  /** The dye's colour, opaque ARGB. */
  static int color(Dye dye) {
    return DYE_COLORS[dye.ordinal()];
  }

  /** Black or white, whichever reads better on the dye's colour. */
  static int textColorOn(Dye dye) {
    int color = color(dye);
    int luma =
        ((color >> RED_SHIFT & BYTE) * RED_WEIGHT
                + (color >> GREEN_SHIFT & BYTE) * GREEN_WEIGHT
                + (color & BYTE) * BLUE_WEIGHT)
            / WEIGHT_TOTAL;
    return luma < DARK_LUMA ? LIGHT_TEXT : DARK_TEXT;
  }

  /** Vanilla's name of the dye colour ("Light Blue"), translated. */
  static Component name(Dye dye) {
    return Component.translatable("color.minecraft." + dye.id());
  }

  /** The item an icon id names, or {@link ItemStack#EMPTY} when there is none or it is gone. */
  static ItemStack icon(String id) {
    Identifier key = id.isEmpty() ? null : Identifier.tryParse(id);
    if (key == null) {
      return ItemStack.EMPTY;
    }
    Item item = BuiltInRegistries.ITEM.getOptional(key).orElse(Items.AIR);
    return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
  }

  /** "800, 64, -240". */
  static String coordinates(int x, int y, int z) {
    return x + COORDINATE_SEPARATOR + y + COORDINATE_SEPARATOR + z;
  }

  /** "800, 64, -240 · Overworld". */
  static Component position(Place place) {
    return Component.translatable(
        "notebook.place.position",
        coordinates(place.x(), place.y(), place.z()),
        dimension(place.dimension()));
  }

  /**
   * A dimension's name: Overworld, The Nether or The End translated; any other (modded) shown by
   * its id.
   */
  static Component dimension(String id) {
    return switch (id) {
      case Place.OVERWORLD -> Component.translatable("notebook.dimension.overworld");
      case Place.NETHER -> Component.translatable("notebook.dimension.the_nether");
      case Place.END -> Component.translatable("notebook.dimension.the_end");
      default -> Component.literal(id);
    };
  }

  /**
   * Where the place is in the other of Overworld and Nether ("Nether: 100, 64, -30"), or null for
   * other dimensions.
   */
  static @Nullable Component equivalent(Place place) {
    String other = PlaceMath.counterpart(place.dimension());
    if (other == null) {
      return null;
    }
    String at =
        coordinates(
            PlaceMath.equivalent(place.dimension(), place.x()),
            place.y(),
            PlaceMath.equivalent(place.dimension(), place.z()));
    return Component.translatable(
        other.equals(Place.NETHER)
            ? "notebook.place.equivalent.nether"
            : "notebook.place.equivalent.overworld",
        at);
  }
}
