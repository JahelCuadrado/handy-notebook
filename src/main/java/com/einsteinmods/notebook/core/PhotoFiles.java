package com.einsteinmods.notebook.core;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The screenshots in a folder, read only: nothing here writes or deletes. Reads the disk, so never
 * on the render thread.
 */
public final class PhotoFiles {
  /** The newest ones kept. */
  public static final int MAX_PHOTOS = 5000;

  /** Pixels of the biggest picture opened (8K fits): decoded, each takes 4 bytes. */
  public static final long MAX_PIXELS = 40_000_000L;

  private static final String EXTENSION = ".png";
  private static final long PNG_SIGNATURE = 0x89504E470D0A1A0AL;
  private static final int PNG_HEADER = 0x49484452;

  /** How vanilla names a screenshot ({@code Util#getFilenameFormattedDateTime}). */
  private static final String NAME_PATTERN = "uuuu-MM-dd_HH.mm.ss";

  private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern(NAME_PATTERN);

  /** Letters of a name's date: the same as in its pattern but for the year's. */
  private static final int NAME_LENGTH = NAME_PATTERN.length();

  /**
   * A screenshot.
   *
   * @param taken when, in this computer's time
   */
  public record Photo(Path file, LocalDateTime taken) {}

  private PhotoFiles() {}

  /** The folder's screenshots, newest first; none when there is no folder. */
  public static List<Photo> list(Path folder) throws IOException {
    if (!Files.isDirectory(folder)) {
      return List.of();
    }
    List<Photo> photos = new ArrayList<>();
    try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
      for (Path file : files) {
        String name = file.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(EXTENSION) && Files.isRegularFile(file)) {
          LocalDateTime named = dateIn(name);
          photos.add(new Photo(file, named == null ? changed(file) : named));
        }
      }
    }
    photos.sort(
        Comparator.comparing(Photo::taken)
            .thenComparing(photo -> photo.file().getFileName().toString())
            .reversed());
    return List.copyOf(photos.subList(0, Math.min(MAX_PHOTOS, photos.size())));
  }

  /** The date vanilla wrote in a screenshot's name (kept when the file is copied), or null. */
  static @Nullable LocalDateTime dateIn(String name) {
    if (name.length() < NAME_LENGTH) {
      return null;
    }
    try {
      return LocalDateTime.parse(name.substring(0, NAME_LENGTH), NAME);
    } catch (DateTimeException renamed) {
      return null;
    }
  }

  private static LocalDateTime changed(Path file) throws IOException {
    return LocalDateTime.ofInstant(
        Files.getLastModifiedTime(file).toInstant(), ZoneId.systemDefault());
  }

  /** Whether the file starts as a PNG of a size that can be opened, without decoding it. */
  public static boolean readable(Path file) throws IOException {
    try (DataInputStream in = new DataInputStream(Files.newInputStream(file))) {
      if (in.readLong() != PNG_SIGNATURE) {
        return false;
      }
      in.readInt();
      if (in.readInt() != PNG_HEADER) {
        return false;
      }
      long width = in.readInt();
      long height = in.readInt();
      return width > 0 && height > 0 && width * height <= MAX_PIXELS;
    }
  }
}
