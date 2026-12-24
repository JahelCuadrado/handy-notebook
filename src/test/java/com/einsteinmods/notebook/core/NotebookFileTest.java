package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NotebookFileTest {
  private static final Instant NOW = Instant.parse("2026-12-21T14:05:09Z");

  @TempDir Path folder;

  private Path file() {
    return folder.resolve("world").resolve("notebook.json");
  }

  @Test
  void missingFileIsAnEmptyNotebook() throws IOException {
    NotebookFile.Loaded loaded = NotebookFile.load(file(), NOW);
    assertEquals(Notebook.EMPTY, loaded.notebook());
    assertEquals(NotebookFile.Status.OK, loaded.status());
  }

  @Test
  void savesAndLoadsBackWithoutLeavingTheTempFile() throws IOException {
    Notebook notebook =
        Notebook.EMPTY
            .withBoardAdded("Base")
            .withBoardReplaced(
                0,
                Board.named("Base")
                    .withColumnAdded("Projects")
                    .withCardAdded(0, new Card("Farm", "x", false)));
    NotebookFile.save(file(), notebook);
    assertEquals(notebook, NotebookFile.load(file(), NOW).notebook());
    assertFalse(
        Files.exists(file().resolveSibling(file().getFileName() + NotebookFile.TEMP_SUFFIX)));
    // Saving again replaces the file.
    NotebookFile.save(file(), Notebook.EMPTY);
    assertEquals(Notebook.EMPTY, NotebookFile.load(file(), NOW).notebook());
  }

  @Test
  void damagedFileOpensEmptyAndIsKeptAsBad() throws IOException {
    Files.createDirectories(file().getParent());
    byte[] damaged =
        "{\"version\": 1, \"boards\": [{\"title\": \"Ba".getBytes(StandardCharsets.UTF_8);
    Files.write(file(), damaged);
    NotebookFile.Loaded loaded = NotebookFile.load(file(), NOW);
    assertEquals(Notebook.EMPTY, loaded.notebook());
    assertEquals(NotebookFile.Status.RECOVERED, loaded.status());
    Path copy = file().resolveSibling("notebook.json.bad-20261221-140509");
    assertEquals(copy, loaded.badCopy());
    assertArrayEquals(damaged, Files.readAllBytes(copy));
  }

  @Test
  void bytesThatAreNotUtf8AreDamagedToo() throws IOException {
    Files.createDirectories(file().getParent());
    Files.write(file(), new byte[] {'{', (byte) 0xC3, (byte) 0x28, '}'});
    assertEquals(NotebookFile.Status.RECOVERED, NotebookFile.load(file(), NOW).status());
    assertTrue(Files.exists(file().resolveSibling("notebook.json.bad-20261221-140509")));
  }

  @Test
  void damagedCopiesNeverReplaceEarlierOnes() throws IOException {
    Files.createDirectories(file().getParent());
    for (int round = 0; round < 3; round++) {
      Files.writeString(file(), "broken " + round);
      NotebookFile.load(file(), NOW);
    }
    try (Stream<Path> files = Files.list(file().getParent())) {
      List<String> copies =
          files
              .map(path -> path.getFileName().toString())
              .filter(name -> name.contains(".bad-"))
              .sorted()
              .toList();
      assertEquals(
          List.of(
              "notebook.json.bad-20261221-140509",
              "notebook.json.bad-20261221-140509-2",
              "notebook.json.bad-20261221-140509-3"),
          copies);
    }
    assertEquals(
        "broken 0", Files.readString(file().resolveSibling("notebook.json.bad-20261221-140509")));
  }

  @Test
  void newerVersionIsReadButFlaggedAndNotCopied() throws IOException {
    Files.createDirectories(file().getParent());
    Files.writeString(
        file(), "{\"version\": 2, \"boards\": [{\"title\": \"Base\"}], \"places\": []}");
    NotebookFile.Loaded loaded = NotebookFile.load(file(), NOW);
    assertEquals(NotebookFile.Status.NEWER, loaded.status());
    assertEquals(Notebook.EMPTY.withBoardAdded("Base"), loaded.notebook());
    try (Stream<Path> files = Files.list(file().getParent())) {
      assertEquals(1, files.count());
    }
  }
}
