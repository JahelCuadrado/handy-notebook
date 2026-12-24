package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;

/**
 * The pictures of a world's shared albums: {@code data/notebook/photos/<album>/<photo>.jpg}. Which
 * ones an album has is in the live boards' file; one here that no album names (a crash between both
 * writes) is left alone. Reads and writes the disk: never on the server thread.
 *
 * @param root the folder with one folder per album
 */
record PhotoFolder(Path root) {
  private static final Logger LOGGER = LogUtils.getLogger();
  private static final byte[] NOTHING = new byte[0];
  private static final String PATH = "notebook/photos";
  private static final String EXTENSION = ".jpg";

  static PhotoFolder in(Path dataFolder) {
    return new PhotoFolder(dataFolder.resolve(PATH));
  }

  /** Ids hold only {@code a-z 0-9 -}: they never name another folder. */
  Path file(String album, String photo) {
    return root.resolve(album).resolve(photo + EXTENSION);
  }

  boolean write(String album, String photo, byte[] jpeg) {
    Path file = file(album, photo);
    try {
      NotebookFile.writeAtomically(file, jpeg);
      return true;
    } catch (IOException exception) {
      LOGGER.error("Could not save shared photo {}", file, exception);
      return false;
    }
  }

  /** The picture, or nothing when it is not there, cannot be read or is not one of ours. */
  byte[] read(String album, String photo) {
    Path file = file(album, photo);
    try {
      return Files.size(file) > NotebookLimits.MAX_PHOTO_BYTES ? NOTHING : Files.readAllBytes(file);
    } catch (IOException exception) {
      LOGGER.warn("Could not read shared photo {}", file, exception);
      return NOTHING;
    }
  }

  /** Deletes pictures, and the folder of an album left without any. */
  void delete(List<Path> files) {
    for (Path file : files) {
      try {
        Files.deleteIfExists(file);
        Files.deleteIfExists(file.getParent());
      } catch (DirectoryNotEmptyException others) {
        // The album has more.
      } catch (IOException exception) {
        LOGGER.warn("Could not delete shared photo {}", file, exception);
      }
    }
  }
}
