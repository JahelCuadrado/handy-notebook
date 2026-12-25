package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.Look;
import com.einsteinmods.notebook.core.PlacesLayout;
import com.einsteinmods.notebook.core.Settings;
import com.einsteinmods.notebook.core.SettingsFile;
import com.einsteinmods.notebook.core.StoragePaths;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The player's own {@link Settings}, the same in every world: read from {@value
 * StoragePaths#SETTINGS_FILE} in the game folder the first time the player joins a world, kept in
 * memory, written only when the player changes one. A file that cannot be read or written leaves
 * the default (or the choice made) in memory for this session. Client thread only.
 */
final class SettingsStore {
  private static final Logger LOGGER = LogUtils.getLogger();

  private @Nullable Path file;
  private Settings settings = Settings.DEFAULT;

  /** Reads the file once per game session; later calls do nothing. */
  void load(Minecraft minecraft) {
    if (file != null) {
      return;
    }
    Path target = minecraft.gameDirectory.toPath().resolve(StoragePaths.SETTINGS_FILE);
    file = target;
    try {
      settings = SettingsFile.load(target);
      BookLook.use(settings.look());
    } catch (IOException exception) {
      LOGGER.error("Could not read notebook settings {}", target, exception);
    }
  }

  PlacesLayout placesLayout() {
    return settings.placesLayout();
  }

  /** Remembers the layout and writes the file, if it changed. */
  void setPlacesLayout(PlacesLayout layout) {
    if (layout == settings.placesLayout()) {
      return;
    }
    save(settings.withPlacesLayout(layout));
  }

  boolean placesHereOnly() {
    return settings.placesHereOnly();
  }

  /**
   * Remembers whether only the places of this dimension show and writes the file, if it changed.
   */
  void setPlacesHereOnly(boolean hereOnly) {
    if (hereOnly != settings.placesHereOnly()) {
      save(settings.withPlacesHereOnly(hereOnly));
    }
  }

  boolean liveCursors() {
    return settings.liveCursors();
  }

  /** Remembers whether the others' mice show and writes the file, if it changed. */
  void setLiveCursors(boolean shown) {
    if (shown != settings.liveCursors()) {
      save(settings.withLiveCursors(shown));
    }
  }

  Look look() {
    return settings.look();
  }

  /** Changes the look, remembers it and writes the file, if it changed. */
  void setLook(Look look) {
    if (look != settings.look()) {
      BookLook.use(look);
      save(settings.withLook(look));
    }
  }

  /** Whether what is pinned shows on the game screen. */
  boolean pinsShown() {
    return settings.pinsShown();
  }

  /** Remembers whether what is pinned shows and writes the file, if it changed. */
  void setPinsShown(boolean shown) {
    if (shown != settings.pinsShown()) {
      save(settings.withPinsShown(shown));
    }
  }

  /** Whether the world shows through what is pinned, unless its own button says otherwise. */
  boolean pinsClear() {
    return settings.pinsClear();
  }

  /** Remembers whether what is pinned is see-through and writes the file, if it changed. */
  void setPinsClear(boolean clear) {
    if (clear != settings.pinsClear()) {
      save(settings.withPinsClear(clear));
    }
  }

  /** Whether every new screenshot goes to this shared album without asking. */
  boolean autoAlbum(String album) {
    return settings.autoAlbums().contains(album);
  }

  /** Remembers whether new screenshots go to this album and writes the file, if it changed. */
  void setAutoAlbum(String album, boolean auto) {
    if (auto != autoAlbum(album)) {
      save(settings.withAutoAlbum(album, auto));
    }
  }

  /** The icon of the player's own places or screenshots, empty for none. */
  String ownIcon(LiveKind kind) {
    return kind == LiveKind.PHOTOS ? settings.photosIcon() : settings.placesIcon();
  }

  /** Remembers the icon of the player's own places or screenshots and writes the file. */
  void setOwnIcon(LiveKind kind, String icon) {
    if (!icon.equals(ownIcon(kind))) {
      save(kind == LiveKind.PHOTOS ? settings.withPhotosIcon(icon) : settings.withPlacesIcon(icon));
    }
  }

  private void save(Settings next) {
    settings = next;
    Path target = file;
    if (target == null) {
      return;
    }
    try {
      SettingsFile.save(target, settings);
    } catch (IOException exception) {
      LOGGER.error("Could not save notebook settings {}", target, exception);
    }
  }
}
