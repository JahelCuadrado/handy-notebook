package com.einsteinmods.notebook.core;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The structures a quickly saved place is named after, with the icon it gets. Left out on purpose:
 * buried treasure and nether fossils, which would tell the player about something they have not
 * found.
 */
public enum Landmark {
  VILLAGE("bell", true),
  ABANDONED_CAMP("campfire", true),
  PILLAGER_OUTPOST("crossbow", true),
  ANCIENT_CITY("sculk_shrieker", false),
  BASTION_REMNANT("gilded_blackstone", false),
  DESERT_PYRAMID("chiseled_sandstone", false),
  END_CITY("purpur_block", false),
  FORTRESS("nether_bricks", false),
  IGLOO("snow_block", false),
  JUNGLE_PYRAMID("mossy_cobblestone", false),
  MANSION("dark_oak_log", false),
  MINESHAFT("rail", false),
  MONUMENT("prismarine", false),
  OCEAN_RUIN("mossy_stone_bricks", false),
  RUINED_PORTAL("crying_obsidian", false),
  SHIPWRECK("oak_boat", false),
  STRONGHOLD("ender_eye", false),
  SWAMP_HUT("cauldron", false),
  TRAIL_RUINS("brush", false),
  TRIAL_CHAMBERS("trial_key", false);

  private static final String VANILLA = "minecraft:";
  private static final char VARIANT = '_';

  /** {@code values()} clones its array on every call: read once. */
  private static final Landmark[] ALL = values();

  private final String id;
  private final String icon;
  private final boolean open;

  Landmark(String icon, boolean open) {
    this.id = name().toLowerCase(Locale.ROOT);
    this.icon = VANILLA + icon;
    this.open = open;
  }

  /** How it is sent, and the end of its translation key. */
  public String id() {
    return id;
  }

  /** An item id. */
  public String icon() {
    return icon;
  }

  /** The key of its name. */
  public String nameKey() {
    return "notebook.structure." + id;
  }

  /**
   * Whether standing between its pieces is being in it, as between a village's houses; in the
   * others only inside one of them counts.
   */
  public boolean isOpen() {
    return open;
  }

  /** The one {@link #id} names, or null. */
  public static @Nullable Landmark byId(String id) {
    for (Landmark landmark : ALL) {
      if (landmark.id.equals(id)) {
        return landmark;
      }
    }
    return null;
  }

  /**
   * The one a vanilla structure is, or null for the others.
   *
   * @param structure its id; the variants count as the same ({@code minecraft:village_desert})
   */
  public static @Nullable Landmark ofStructure(String structure) {
    if (!structure.startsWith(VANILLA)) {
      return null;
    }
    String path = structure.substring(VANILLA.length());
    for (Landmark landmark : ALL) {
      if (path.startsWith(landmark.id)
          && (path.length() == landmark.id.length()
              || path.charAt(landmark.id.length()) == VARIANT)) {
        return landmark;
      }
    }
    return null;
  }
}
