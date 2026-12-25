package com.einsteinmods.notebook.core;

import java.util.Map;

/** The icon a quickly saved place gets from its biome: an item that looks like it. */
public final class BiomeIcons {
  private static final String VANILLA = "minecraft:";

  private static final Map<String, String> ICONS =
      Map.ofEntries(
          Map.entry("badlands", "red_sand"),
          Map.entry("bamboo_jungle", "bamboo"),
          Map.entry("basalt_deltas", "basalt"),
          Map.entry("beach", "sand"),
          Map.entry("birch_forest", "birch_sapling"),
          Map.entry("cherry_grove", "cherry_sapling"),
          Map.entry("cold_ocean", "cod"),
          Map.entry("crimson_forest", "crimson_nylium"),
          Map.entry("dappled_forest", "oak_leaves"),
          Map.entry("dark_forest", "dark_oak_sapling"),
          Map.entry("deep_cold_ocean", "cod"),
          Map.entry("deep_dark", "sculk"),
          Map.entry("deep_frozen_ocean", "blue_ice"),
          Map.entry("deep_lukewarm_ocean", "kelp"),
          Map.entry("deep_ocean", "kelp"),
          Map.entry("desert", "cactus"),
          Map.entry("dripstone_caves", "pointed_dripstone"),
          Map.entry("end_barrens", "end_stone"),
          Map.entry("end_highlands", "chorus_flower"),
          Map.entry("end_midlands", "chorus_fruit"),
          Map.entry("eroded_badlands", "red_sandstone"),
          Map.entry("flower_forest", "allium"),
          Map.entry("forest", "oak_sapling"),
          Map.entry("frozen_ocean", "packed_ice"),
          Map.entry("frozen_peaks", "packed_ice"),
          Map.entry("frozen_river", "ice"),
          Map.entry("grove", "powder_snow_bucket"),
          Map.entry("ice_caves", "blue_ice"), // Minecraft 26.4
          Map.entry("ice_spikes", "packed_ice"),
          Map.entry("jagged_peaks", "goat_horn"),
          Map.entry("jungle", "jungle_sapling"),
          Map.entry("lukewarm_ocean", "tropical_fish"),
          Map.entry("lush_caves", "moss_block"),
          Map.entry("mangrove_swamp", "mangrove_propagule"),
          Map.entry("meadow", "cornflower"),
          Map.entry("mushroom_fields", "red_mushroom"),
          Map.entry("nether_wastes", "netherrack"),
          Map.entry("ocean", "water_bucket"),
          Map.entry("old_growth_birch_forest", "birch_log"),
          Map.entry("old_growth_pine_taiga", "podzol"),
          Map.entry("old_growth_spruce_taiga", "spruce_log"),
          Map.entry("pale_garden", "pale_oak_sapling"),
          Map.entry("plains", "grass_block"),
          Map.entry("river", "salmon"),
          Map.entry("savanna", "acacia_sapling"),
          Map.entry("savanna_plateau", "acacia_log"),
          Map.entry("small_end_islands", "end_stone"),
          Map.entry("snowy_beach", "snowball"),
          Map.entry("snowy_plains", "snow_block"),
          Map.entry("snowy_slopes", "snow_block"),
          Map.entry("snowy_taiga", "spruce_sapling"),
          Map.entry("soul_sand_valley", "soul_sand"),
          Map.entry("sparse_jungle", "melon"),
          Map.entry("stony_peaks", "calcite"),
          Map.entry("stony_shore", "stone"),
          Map.entry("sulfur_caves", "sulfur"),
          Map.entry("sunflower_plains", "sunflower"),
          Map.entry("swamp", "lily_pad"),
          Map.entry("taiga", "spruce_sapling"),
          Map.entry("the_end", "end_stone"),
          Map.entry("the_void", "barrier"),
          Map.entry("warm_ocean", "brain_coral"),
          Map.entry("warped_forest", "warped_nylium"),
          Map.entry("windswept_forest", "spruce_sapling"),
          Map.entry("windswept_gravelly_hills", "gravel"),
          Map.entry("windswept_hills", "stone"),
          Map.entry("windswept_savanna", "acacia_sapling"),
          Map.entry("wooded_badlands", "terracotta"));

  private BiomeIcons() {}

  /** An item id, or empty for a biome of another mod. */
  public static String of(String biome) {
    String item = biome.startsWith(VANILLA) ? ICONS.get(biome.substring(VANILLA.length())) : null;
    return item == null ? "" : VANILLA + item;
  }
}
