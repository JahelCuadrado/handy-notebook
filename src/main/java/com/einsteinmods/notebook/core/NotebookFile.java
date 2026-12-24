package com.einsteinmods.notebook.core;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes one notebook file (plain {@code java.nio}, no game types).
 *
 * <p>A file that cannot be understood ({@link NotebookFormatException}, or bytes that are not
 * UTF-8) is copied next to it as {@code <name>.bad-<UTC time>} (never over an earlier copy) and
 * read as an empty notebook, so the next save cannot lose it. A file written by a later version is
 * read as far as possible and flagged {@link Status#NEWER}: the caller must not save over it.
 * Saving writes a temporary file and moves it over the old one, atomically where the file system
 * allows: a crash mid-save leaves the old file whole.
 */
public final class NotebookFile {
  public static final String BAD_SUFFIX = ".bad-";
  public static final String TEMP_SUFFIX = ".tmp";

  private static final DateTimeFormatter BAD_TIME =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
  private static final String COPY_NUMBER_SEPARATOR = "-";

  /** How a file was read. */
  public enum Status {
    /** Read normally (or there was no file yet). */
    OK,
    /** Damaged: set aside as a {@code .bad-} copy, an empty notebook in its place. */
    RECOVERED,
    /** Written by a later version: shown, never saved over. */
    NEWER
  }

  /**
   * What {@link #load} found: the notebook, how it was read, and the damaged copy (null unless
   * {@link Status#RECOVERED}).
   */
  public record Loaded(Notebook notebook, Status status, @Nullable Path badCopy) {}

  private NotebookFile() {}

  /**
   * The notebook in {@code file}: empty when there is none; empty and {@link Status#RECOVERED} when
   * it was damaged (then copied aside); read but {@link Status#NEWER} when a later version wrote
   * it.
   *
   * @param now names the damaged copy
   * @throws IOException when the file exists but cannot be read (or the damaged copy cannot be
   *     made): the caller must then not save over it
   */
  public static Loaded load(Path file, Instant now) throws IOException {
    if (!Files.exists(file)) {
      return new Loaded(Notebook.EMPTY, Status.OK, null);
    }
    try {
      NotebookJson.Parsed parsed =
          NotebookJson.parse(Files.readString(file, StandardCharsets.UTF_8));
      return new Loaded(parsed.notebook(), parsed.newer() ? Status.NEWER : Status.OK, null);
    } catch (NotebookFormatException | CharacterCodingException damaged) {
      return new Loaded(Notebook.EMPTY, Status.RECOVERED, copyAside(file, now));
    }
  }

  public static void save(Path file, Notebook notebook) throws IOException {
    writeAtomically(file, NotebookJson.write(notebook));
  }

  /**
   * Writes {@code text} to a temporary file next to {@code file} and moves it over {@code file},
   * atomically where the file system allows: a crash mid-write leaves the old file whole.
   */
  static void writeAtomically(Path file, String text) throws IOException {
    writeAtomically(file, text.getBytes(StandardCharsets.UTF_8));
  }

  /** {@link #writeAtomically(Path, String)}, of any bytes. */
  public static void writeAtomically(Path file, byte[] bytes) throws IOException {
    Path parent = file.toAbsolutePath().getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Path temp = file.resolveSibling(file.getFileName() + TEMP_SUFFIX);
    Files.write(temp, bytes);
    try {
      Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException notAtomic) {
      Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /** A time as file names carry it: {@code 20261221-140509}, UTC. */
  public static String timestamp(Instant time) {
    return BAD_TIME.format(time);
  }

  /**
   * Copies {@code file} to {@code <name>.bad-<UTC time>}, adding {@code -2}, {@code -3}… when that
   * name is taken: an earlier damaged copy is never replaced.
   */
  public static Path copyAside(Path file, Instant now) throws IOException {
    String base = file.getFileName() + BAD_SUFFIX + timestamp(now);
    Path copy = file.resolveSibling(base);
    for (int number = 2; ; number++) {
      try {
        return Files.copy(file, copy);
      } catch (FileAlreadyExistsException taken) {
        copy = file.resolveSibling(base + COPY_NUMBER_SEPARATOR + number);
      }
    }
  }
}
