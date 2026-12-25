package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsFileTest {
  private static final Settings GRID = Settings.DEFAULT.withPlacesLayout(PlacesLayout.GRID);

  @Test
  void roundTripsEveryLayout() {
    for (PlacesLayout layout : PlacesLayout.values()) {
      Settings settings = Settings.DEFAULT.withPlacesLayout(layout);
      assertEquals(settings, SettingsFile.parse(SettingsFile.write(settings)));
    }
  }

  @Test
  void remembersWhetherTheMiceOfOthersShow() {
    Settings hidden = GRID.withLiveCursors(false);
    assertEquals(hidden, SettingsFile.parse(SettingsFile.write(hidden)));
    assertEquals(true, Settings.DEFAULT.liveCursors());
    assertEquals(
        GRID, SettingsFile.parse("{\"places_layout\": \"grid\", \"live_cursors\": \"no\"}"));
  }

  @Test
  void remembersTheLook() {
    for (Look look : Look.values()) {
      Settings chosen = GRID.withLook(look);
      assertEquals(chosen, SettingsFile.parse(SettingsFile.write(chosen)));
    }
    assertEquals(Look.BOOK, Settings.DEFAULT.look());
    assertEquals(GRID, SettingsFile.parse("{\"places_layout\": \"grid\", \"look\": 1}"));
    assertEquals(GRID, SettingsFile.parse("{\"places_layout\": \"grid\", \"look\": \"no\"}"));
  }

  @Test
  void remembersWhetherOnlyThisDimensionsPlacesShow() {
    Settings all = GRID.withPlacesHereOnly(false);
    assertEquals(all, SettingsFile.parse(SettingsFile.write(all)));
    assertEquals(true, Settings.DEFAULT.placesHereOnly());
    assertEquals(
        GRID, SettingsFile.parse("{\"places_layout\": \"grid\", \"places_here_only\": 0}"));
  }

  @Test
  void remembersTheAutomaticAlbums() {
    Settings two = GRID.withAutoAlbum("one", true).withAutoAlbum("two", true);
    assertEquals(two, SettingsFile.parse(SettingsFile.write(two)));
    assertEquals(List.of("two"), two.withAutoAlbum("one", false).autoAlbums());
    assertEquals(List.of(), Settings.DEFAULT.autoAlbums(), "every album asks until told");
    assertEquals(
        List.of("one"),
        SettingsFile.parse("{\"auto_albums\": [\"one\", 2, \"../up\", \"one\", null]}")
            .autoAlbums());
    assertEquals(GRID, SettingsFile.parse("{\"places_layout\": \"grid\", \"auto_albums\": true}"));
  }

  @Test
  void remembersTheIconsOfThePlayersOwnLists() {
    Settings both = GRID.withPlacesIcon("minecraft:map").withPhotosIcon("minecraft:spyglass");
    assertEquals(both, SettingsFile.parse(SettingsFile.write(both)));
    assertEquals("", Settings.DEFAULT.placesIcon());
    assertEquals("", Settings.DEFAULT.photosIcon());
    assertEquals(
        GRID,
        SettingsFile.parse(
            "{\"places_layout\": \"grid\", \"places_icon\": 1, \"photos_icon\": \"no id!\"}"));
  }

  @Test
  void remembersWhetherPinsShow() {
    Settings hidden = GRID.withPinsShown(false);
    assertEquals(hidden, SettingsFile.parse(SettingsFile.write(hidden)));
    assertEquals(hidden.withLook(Look.PLAIN), GRID.withLook(Look.PLAIN).withPinsShown(false));
    assertTrue(SettingsFile.parse("{\"pins_shown\": 0}").pinsShown());
  }

  @Test
  void remembersWhetherPinsAreSeeThrough() {
    Settings clear = GRID.withPinsClear(true);
    assertEquals(clear, SettingsFile.parse(SettingsFile.write(clear)));
    assertEquals(clear.withPinsShown(false), GRID.withPinsShown(false).withPinsClear(true));
    assertFalse(SettingsFile.parse("{\"pins_clear\": 1}").pinsClear());
  }

  @Test
  void aFullListOfAlbumsStillFitsItsFile() {
    String longest = "a:" + "b".repeat(NotebookLimits.MAX_ITEM_ID_LENGTH - 2);
    Settings many = Settings.DEFAULT.withPlacesIcon(longest).withPhotosIcon(longest);
    for (int album = 0; album <= Settings.MAX_AUTO_ALBUMS; album++) {
      many = many.withAutoAlbum(LiveIds.newId(), true);
    }
    assertEquals(Settings.MAX_AUTO_ALBUMS, many.autoAlbums().size());
    assertTrue(SettingsFile.write(many).length() < SettingsFile.MAX_BYTES);
    assertEquals(many, SettingsFile.parse(SettingsFile.write(many)));
  }

  @Test
  void readsTheListByDefault() {
    assertEquals(PlacesLayout.LIST, Settings.DEFAULT.placesLayout());
    assertEquals(Settings.DEFAULT, SettingsFile.parse("{}"));
  }

  @Test
  void ignoresUnknownFieldsAndKeepsKnownOnes() {
    assertEquals(GRID, SettingsFile.parse("{\"places_layout\": \"grid\", \"later\": [1, 2]}"));
  }

  @Test
  void readsAnythingItDoesNotUnderstandAsTheDefault() {
    for (String bad :
        new String[] {
          "",
          "not json",
          "{\"places_layout\": \"grid\"",
          "{places_layout: 'grid'}",
          "[\"grid\"]",
          "\"grid\"",
          "null",
          "{\"places_layout\": 1}",
          "{\"places_layout\": [\"grid\"]}",
          "{\"places_layout\": null}",
          "{\"places_layout\": \"GRID\"}",
          "{\"places_layout\": \"../grid\"}",
          "{\"places_layout\": \"grid\"} trailing",
          "{\"places_layout\": \"grid\"} {}"
        }) {
      assertEquals(Settings.DEFAULT, SettingsFile.parse(bad), bad);
    }
  }

  @Test
  void savesAndLoadsAFile(@TempDir Path folder) throws IOException {
    Path file = folder.resolve(StoragePaths.SETTINGS_FILE);
    assertEquals(Settings.DEFAULT, SettingsFile.load(file), "no file yet");
    SettingsFile.save(file, GRID);
    assertEquals(GRID, SettingsFile.load(file));
    SettingsFile.save(file, Settings.DEFAULT);
    assertEquals(Settings.DEFAULT, SettingsFile.load(file));
    assertEquals(false, Files.exists(file.resolveSibling(file.getFileName() + ".tmp")));
  }

  @Test
  void loadsBytesThatAreNotUtf8AsTheDefault(@TempDir Path folder) throws IOException {
    Path file = folder.resolve("settings.json");
    Files.write(file, new byte[] {'{', (byte) 0xFF, '}'});
    assertEquals(Settings.DEFAULT, SettingsFile.load(file));
  }

  @Test
  void loadsAnOversizedFileAsTheDefault(@TempDir Path folder) throws IOException {
    Path file = folder.resolve("settings.json");
    String padding = " ".repeat(SettingsFile.MAX_BYTES);
    Files.writeString(file, "{\"places_layout\": \"grid\"}" + padding);
    assertEquals(Settings.DEFAULT, SettingsFile.load(file));
  }
}
