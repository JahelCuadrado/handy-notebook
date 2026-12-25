package com.einsteinmods.notebook.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Settings} file, {@value StoragePaths#SETTINGS_FILE} in the game folder: {@code
 * {"places_layout": "grid", "places_here_only": true, "live_cursors": true, "look": "book",
 * "auto_albums": [], "places_icon": "minecraft:map", "photos_icon": "", "pins_shown": true,
 * "pins_clear": false}}.
 *
 * <p>Reading is whitelist-first and never fails: only known fields with known values are read;
 * anything else (unknown fields or values, wrong types, a file that is not strict JSON or not an
 * object, data after the object, a file over {@value #MAX_BYTES} bytes, bytes that are not UTF-8)
 * reads as the default, and the next change writes the file whole. Losing them only brings back the
 * defaults (an album asks again), so nothing is copied aside.
 */
public final class SettingsFile {
  /** Largest file read; a real one is under 3000 bytes (32 albums), so a bigger one is not ours. */
  public static final int MAX_BYTES = 4096;

  private static final String PLACES_LAYOUT_KEY = "places_layout";
  private static final String PLACES_HERE_ONLY_KEY = "places_here_only";
  private static final String LIVE_CURSORS_KEY = "live_cursors";
  private static final String LOOK_KEY = "look";
  private static final String AUTO_ALBUMS_KEY = "auto_albums";
  private static final String PLACES_ICON_KEY = "places_icon";
  private static final String PHOTOS_ICON_KEY = "photos_icon";
  private static final String PINS_SHOWN_KEY = "pins_shown";
  private static final String PINS_CLEAR_KEY = "pins_clear";
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final TypeAdapter<JsonElement> ELEMENTS = GSON.getAdapter(JsonElement.class);

  private SettingsFile() {}

  public static String write(Settings settings) {
    JsonObject root = new JsonObject();
    root.addProperty(PLACES_LAYOUT_KEY, settings.placesLayout().id());
    root.addProperty(PLACES_HERE_ONLY_KEY, settings.placesHereOnly());
    root.addProperty(LIVE_CURSORS_KEY, settings.liveCursors());
    root.addProperty(LOOK_KEY, settings.look().id());
    JsonArray albums = new JsonArray();
    settings.autoAlbums().forEach(albums::add);
    root.add(AUTO_ALBUMS_KEY, albums);
    root.addProperty(PLACES_ICON_KEY, settings.placesIcon());
    root.addProperty(PHOTOS_ICON_KEY, settings.photosIcon());
    root.addProperty(PINS_SHOWN_KEY, settings.pinsShown());
    root.addProperty(PINS_CLEAR_KEY, settings.pinsClear());
    return GSON.toJson(root);
  }

  /** The settings in {@code json}; {@link Settings#DEFAULT} for whatever cannot be understood. */
  public static Settings parse(String json) {
    JsonElement element;
    try (JsonReader reader = new JsonReader(new StringReader(json))) {
      reader.setStrictness(Strictness.STRICT);
      element = ELEMENTS.read(reader);
      if (reader.peek() != JsonToken.END_DOCUMENT) {
        return Settings.DEFAULT;
      }
    } catch (IOException | JsonParseException | IllegalStateException damaged) {
      return Settings.DEFAULT;
    }
    if (element == null || !element.isJsonObject()) {
      return Settings.DEFAULT;
    }
    JsonObject root = element.getAsJsonObject();
    return new Settings(
        PlacesLayout.byId(text(root, PLACES_LAYOUT_KEY)),
        bool(root, PLACES_HERE_ONLY_KEY, Settings.DEFAULT.placesHereOnly()),
        bool(root, LIVE_CURSORS_KEY, Settings.DEFAULT.liveCursors()),
        Look.byId(text(root, LOOK_KEY)),
        albums(root.get(AUTO_ALBUMS_KEY)),
        text(root, PLACES_ICON_KEY),
        text(root, PHOTOS_ICON_KEY),
        bool(root, PINS_SHOWN_KEY, Settings.DEFAULT.pinsShown()),
        bool(root, PINS_CLEAR_KEY, Settings.DEFAULT.pinsClear()));
  }

  private static List<String> albums(@Nullable JsonElement value) {
    List<String> albums = new ArrayList<>();
    if (value != null && value.isJsonArray()) {
      for (JsonElement each : value.getAsJsonArray()) {
        boolean text = each.isJsonPrimitive() && each.getAsJsonPrimitive().isString();
        String id = text ? LiveIds.clean(each.getAsString()) : LiveIds.NONE;
        if (!id.isEmpty() && !albums.contains(id) && albums.size() < Settings.MAX_AUTO_ALBUMS) {
          albums.add(id);
        }
      }
    }
    return albums;
  }

  /** The text under {@code key}, or an empty one, which is no choice's id. */
  private static String text(JsonObject root, String key) {
    JsonElement value = root.get(key);
    return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
        ? value.getAsString()
        : "";
  }

  private static boolean bool(JsonObject root, String key, boolean missing) {
    JsonElement value = root.get(key);
    return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
        ? value.getAsBoolean()
        : missing;
  }

  /**
   * The settings in {@code file}: the default when there is none or it cannot be understood.
   *
   * @throws IOException when the file exists but cannot be read
   */
  public static Settings load(Path file) throws IOException {
    if (!Files.exists(file) || Files.size(file) > MAX_BYTES) {
      return Settings.DEFAULT;
    }
    try {
      return parse(Files.readString(file, StandardCharsets.UTF_8));
    } catch (CharacterCodingException damaged) {
      return Settings.DEFAULT;
    }
  }

  /** Writes {@code settings} to {@code file} whole (see {@link NotebookFile#writeAtomically}). */
  public static void save(Path file, Settings settings) throws IOException {
    NotebookFile.writeAtomically(file, write(settings));
  }
}
