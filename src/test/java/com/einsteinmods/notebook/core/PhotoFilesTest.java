package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhotoFilesTest {
  @TempDir Path folder;

  @Test
  void listsOnlyPicturesNewestFirst() throws IOException {
    Files.createFile(folder.resolve("2026-12-01_10.00.00.png"));
    Files.createFile(folder.resolve("2026-12-23_11.09.58_2.png"));
    Files.createFile(folder.resolve("2026-12-23_11.09.58.png"));
    Files.createFile(folder.resolve("notes.txt"));
    Files.createDirectory(folder.resolve("folder.png"));
    Path renamed = Files.createFile(folder.resolve("My base.PNG"));
    Files.setLastModifiedTime(renamed, FileTime.from(Instant.parse("2020-01-01T12:00:00Z")));

    assertEquals(
        List.of(
            "2026-12-23_11.09.58_2.png",
            "2026-12-23_11.09.58.png",
            "2026-12-01_10.00.00.png",
            "My base.PNG"),
        PhotoFiles.list(folder).stream()
            .map(each -> each.file().getFileName().toString())
            .toList());
  }

  @Test
  void aMissingFolderHasNone() throws IOException {
    assertEquals(List.of(), PhotoFiles.list(folder.resolve("none")));
  }

  @Test
  void readsTheDateInVanillasName() {
    assertEquals(
        LocalDateTime.of(2026, 12, 23, 11, 9, 58), PhotoFiles.dateIn("2026-12-23_11.09.58_2.png"));
    assertNull(PhotoFiles.dateIn("2026-13-45_99.09.58.png"));
    assertNull(PhotoFiles.dateIn("base.png"));
  }

  @Test
  void opensOnlyPicturesOfASaneSize() throws IOException {
    assertTrue(PhotoFiles.readable(png(7680, 4320)));
    assertFalse(PhotoFiles.readable(png(100_000, 100_000)));
    assertFalse(PhotoFiles.readable(png(-1, 10)));
    assertFalse(PhotoFiles.readable(Files.write(folder.resolve("text.png"), new byte[64])));
  }

  private Path png(int width, int height) throws IOException {
    ByteBuffer bytes = ByteBuffer.allocate(24);
    bytes.putLong(0x89504E470D0A1A0AL).putInt(13).putInt(0x49484452).putInt(width).putInt(height);
    return Files.write(folder.resolve("size.png"), bytes.array());
  }
}
