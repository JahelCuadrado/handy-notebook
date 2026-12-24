package com.einsteinmods.notebook.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookJson;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.OwnNotebookStatus;
import com.einsteinmods.notebook.core.StoragePaths;
import com.einsteinmods.notebook.network.OwnNotebookAnswerPayload;
import com.einsteinmods.notebook.network.OwnNotebookPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OwnNotebooksTest {
  private static final UUID ALEX = new UUID(1, 1);
  private static final UUID STEVE = new UUID(2, 2);
  private static final byte[] NOTHING = new byte[0];

  private record Sent(UUID player, OwnNotebookAnswerPayload answer) {}

  @TempDir private Path data;
  private final List<Sent> sent = new ArrayList<>();
  private OwnNotebooks notebooks;

  @BeforeEach
  void startServer() {
    notebooks =
        new OwnNotebooks(
            data, Runnable::run, (player, answer) -> sent.add(new Sent(player, answer)), () -> 0L);
  }

  private static byte[] notebook(String board) {
    return NotebookJson.writeCompact(Notebook.EMPTY.withBoardAdded(board))
        .getBytes(StandardCharsets.UTF_8);
  }

  private OwnNotebookAnswerPayload ask(UUID player) {
    notebooks.handle(player, new OwnNotebookPayload(7, false, NOTHING));
    return answerTo(player, 7);
  }

  private OwnNotebookStatus save(UUID player, byte[] content) {
    notebooks.handle(player, new OwnNotebookPayload(8, true, content));
    return answerTo(player, 8).status();
  }

  private OwnNotebookAnswerPayload answerTo(UUID player, int number) {
    Sent last = sent.getLast();
    assertEquals(player, last.player());
    assertEquals(number, last.answer().number());
    return last.answer();
  }

  @Test
  void eachPlayerHasTheirOwnWhoeverHosts() {
    assertEquals(OwnNotebookStatus.NONE, ask(ALEX).status());
    assertEquals(OwnNotebookStatus.STORED, save(ALEX, notebook("Alex's")));
    assertEquals(OwnNotebookStatus.NONE, ask(STEVE).status());
    assertEquals(OwnNotebookStatus.STORED, save(STEVE, notebook("Steve's")));

    startServer(); // Another day, another host, the same world folder.
    assertEquals(OwnNotebookStatus.FOUND, ask(ALEX).status());
    assertArrayEquals(notebook("Alex's"), ask(ALEX).content());
    assertArrayEquals(notebook("Steve's"), ask(STEVE).content());
  }

  @Test
  void whatDoesNotReadIsNotStored() {
    save(ALEX, notebook("Alex's"));
    byte[] garbage = "not a notebook".getBytes(StandardCharsets.UTF_8);
    assertEquals(OwnNotebookStatus.NOT_STORED, save(ALEX, garbage));
    assertArrayEquals(notebook("Alex's"), ask(ALEX).content());
  }

  @Test
  void aDamagedFileIsSetAsideOnce() throws IOException {
    Path file = StoragePaths.playerFile(data, ALEX);
    Files.createDirectories(file.getParent());
    Files.writeString(file, "broken");
    assertEquals(OwnNotebookStatus.RECOVERED, ask(ALEX).status());
    assertFalse(Files.exists(file));
    assertEquals(OwnNotebookStatus.NONE, ask(ALEX).status());
    try (Stream<Path> files = Files.list(file.getParent())) {
      List<Path> left = files.toList();
      assertEquals(1, left.size());
      assertEquals("broken", Files.readString(left.getFirst()));
    }
  }

  @Test
  void tooManyRequestsAreRefusedWithAnAnswer() {
    for (int request = 0; request < NotebookLimits.MAX_NOTEBOOK_REQUESTS; request++) {
      assertEquals(OwnNotebookStatus.STORED, save(ALEX, notebook("Alex's")));
    }
    assertEquals(OwnNotebookStatus.NOT_STORED, save(ALEX, notebook("One more")));
    assertEquals(OwnNotebookStatus.STORED, save(STEVE, notebook("Steve's")));
    assertTrue(Files.exists(StoragePaths.playerFile(data, STEVE)));
  }
}
