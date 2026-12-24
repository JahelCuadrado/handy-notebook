package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class IconSearchTest {
  private static final IconSearch SEARCH =
      new IconSearch(
          List.of("Diamond", "Diamond Sword", "Stone", "Bloque de diamante", "Dirt"),
          List.of(
              "minecraft:diamond",
              "minecraft:diamond_sword",
              "minecraft:stone",
              "minecraft:diamond_block",
              "minecraft:dirt"));

  private static int[] matches(String query) {
    int[] out = new int[SEARCH.size()];
    return Arrays.copyOf(out, SEARCH.filter(query, out));
  }

  @Test
  void findsDiamondItemsByAPieceOfTheirName() {
    assertArrayEquals(new int[] {0, 1, 3}, matches("diam"));
    assertArrayEquals(new int[] {0, 1, 3}, matches("  DIAM "));
  }

  @Test
  void findsItemsByTheirIdOrTranslatedName() {
    assertArrayEquals(new int[] {3}, matches("diamond_block"));
    assertArrayEquals(new int[] {3}, matches("bloque"));
    assertArrayEquals(new int[] {}, matches("emerald"));
  }

  @Test
  void aBlankSearchShowsEverything() {
    assertArrayEquals(new int[] {0, 1, 2, 3, 4}, matches(" "));
  }

  @Test
  void refusesMismatchedLists() {
    assertThrows(IllegalArgumentException.class, () -> new IconSearch(List.of("a"), List.of()));
  }
}
