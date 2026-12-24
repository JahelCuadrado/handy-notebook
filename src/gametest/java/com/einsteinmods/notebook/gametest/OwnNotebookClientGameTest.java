package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.LiveBoardsClientGameTest.closeNotebook;
import static com.einsteinmods.notebook.gametest.LiveBoardsClientGameTest.stopSharing;
import static com.einsteinmods.notebook.gametest.LiveBoardsClientGameTest.titles;
import static com.einsteinmods.notebook.gametest.LiveBoardsClientGameTest.waitForLive;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.check;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkShown;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.click;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.guiPoint;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.newBoard;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.notebookScreen;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.openFromPauseMenu;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.ownFile;

import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.ShareScreen;
import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.StickyNote;
import com.einsteinmods.notebook.core.StoragePaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Whose notebook is opened. A guest of a real server has theirs kept there: each change is on its
 * disk without closing the notebook, it is back on the next visit, a shared board comes back to it,
 * and changes too big for the server stay on this computer. Taking that file to a world this player
 * opens shows the same notebook; the notebook of someone else who hosted that world is neither
 * shown nor touched; and the single notebook older builds kept goes to whoever opens it first.
 */
public final class OwnNotebookClientGameTest implements FabricClientGameTest {
  private static final UUID ALEX = new UUID(7, 7);
  private static final int TOAST_TICKS = 20;
  private static final String SHARE_KEY = "notebook.share";
  private static final String REAL_TIME_KEY = "notebook.live.mode.live";

  @Override
  public void runTest(ClientGameTestContext context) {
    if (DemoGifsClientGameTest.recording()) {
      return;
    }
    Notebook guest = asGuest(context);
    asHost(context, guest);
  }

  private static Notebook asGuest(ClientGameTestContext context) {
    try (TestDedicatedServerContext server = context.worldBuilder().createServer()) {
      Path data =
          server.computeOnServer(running -> running.getWorldPath(LevelResource.DATA).normalize());
      Path file;
      try (TestDedicatedServerConnection connection = server.connect()) {
        connection.waitForChunksRender();
        UUID self = context.computeOnClient(client -> client.player.getUUID());
        file = StoragePaths.playerFile(data, self);
        openFromPauseMenu(context);
        checkShown(context, NotebookScreen::shownNotebook, Notebook.EMPTY, "nothing there yet");
        newBoard(context, "Guest");
        newBoard(context, "Shared");
        waitForTitles(context, file, List.of("Guest", "Shared"));
        shareAndTakeBack(context, file);
        closeNotebook(context);
      }
      Notebook left = read(file);
      try (TestDedicatedServerConnection connection = server.connect()) {
        connection.waitForChunksRender();
        openFromPauseMenu(context);
        checkShown(context, NotebookScreen::shownNotebook, left, "the server gives it back");
        context.runOnClient(client -> notebookScreen(client).replaceNotebook(tooBig()));
        closeNotebook(context);
      }
      context.waitTicks(TOAST_TICKS);
      context.takeScreenshot("notebook-unsent-toast");
      check(context, read(file), left, "what the server cannot take leaves its file as it was");
      check(context, unsent(context), List.of(tooBig()), "and stays on this computer");
      return left;
    }
  }

  /** The board leaves the server's list only once the notebook that has it again is on disk. */
  private static void shareAndTakeBack(ClientGameTestContext context, Path file) {
    Board before =
        context.computeOnClient(client -> notebookScreen(client).shownNotebook().boards().get(1));
    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(ShareScreen.class);
    context.clickScreenButton(REAL_TIME_KEY);
    context.waitTicks(NotebookClientGameTest.SETTLE_TICKS);
    context.clickScreenButton(SHARE_KEY);
    context.waitForScreen(NotebookScreen.class);
    waitForLive(context, before::equals);
    waitForTitles(context, file, List.of("Guest"));
    stopSharing(context);
    waitForTitles(context, file, List.of("Guest", "Shared"));
    context.waitFor(client -> notebookScreen(client).liveBoards().isEmpty());
    checkShown(context, NotebookScreen::shownBoard, 1, "the board that came back is shown");
  }

  private static void asHost(ClientGameTestContext context, Notebook guest) {
    TestWorldSave save;
    Path own;
    Path alexs;
    Notebook alex = Notebook.EMPTY.withBoardAdded("Alex's");
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      save = world.getWorldSave();
      own = ownFile(context, save);
      alexs = own.resolveSibling(ALEX + ".json");
    }
    check(context, unsent(context).size(), 1, "one copy, also after joining another world");
    // Alex hosted yesterday, with this player as a guest.
    write(alexs, alex);
    write(own, guest);
    try (TestSingleplayerContext world = save.open()) {
      world.getConnection().waitForChunksRender();
      openFromPauseMenu(context);
      checkShown(context, NotebookScreen::shownNotebook, guest, "the same as when a guest");
      newBoard(context, "Mine");
      closeNotebook(context);
    }
    check(context, titles(own), List.of("Guest", "Shared", "Mine"), "saved as this player's");
    check(context, read(alexs), alex, "Alex's is not touched");

    // Before there was one notebook per player.
    Path old = save.getSaveDirectory().resolve(StoragePaths.OLD_WORLD_FILE_NAME);
    try {
      Files.move(own, old);
    } catch (IOException exception) {
      throw new AssertionError("cannot move " + own, exception);
    }
    try (TestSingleplayerContext world = save.open()) {
      world.getConnection().waitForChunksRender();
      openFromPauseMenu(context);
      closeNotebook(context);
    }
    check(context, titles(own), List.of("Guest", "Shared", "Mine"), "the old one is theirs now");
    check(context, Files.exists(old), false, "and nobody else's");
  }

  private static Notebook tooBig() {
    Card card = new Card("Long", "x".repeat(NotebookLimits.MAX_TEXT_LENGTH), false);
    Notebook notebook = Notebook.EMPTY;
    int cards = NotebookLimits.MAX_CARDS_PER_NOTEBOOK;
    int boards = cards / NotebookLimits.MAX_CARDS_PER_BOARD;
    for (int board = 0; board < boards; board++) {
      notebook = notebook.withBoardAdded("Big", List.of("All"));
      Board full = notebook.boards().get(board);
      for (int index = 0; index < NotebookLimits.MAX_CARDS_PER_BOARD; index++) {
        full = full.withCardAdded(0, card);
      }
      notebook = notebook.withBoardReplaced(board, full);
    }
    // Every card alone is under the limit; the notes take the whole over it.
    String text = "x".repeat(NotebookLimits.MAX_NOTE_TEXT_LENGTH);
    for (int note = 0; note < NotebookLimits.MAX_NOTES; note++) {
      notebook = notebook.withNoteAdded(0, new StickyNote(text, StickyNote.DEFAULT_COLOR, 0, 0));
    }
    return notebook;
  }

  private static List<Notebook> unsent(ClientGameTestContext context) {
    Path folder =
        context.computeOnClient(
            client -> client.gameDirectory.toPath().resolve(StoragePaths.UNSENT_FOLDER));
    try (Stream<Path> files = Files.list(folder)) {
      return files.map(OwnNotebookClientGameTest::read).toList();
    } catch (IOException exception) {
      throw new AssertionError("cannot list " + folder, exception);
    }
  }

  private static void waitForTitles(ClientGameTestContext context, Path file, List<String> titles) {
    context.waitFor(client -> Files.exists(file) && titles(file).equals(titles));
  }

  private static Notebook read(Path file) {
    try {
      return NotebookFile.load(file, Instant.now()).notebook();
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }

  private static void write(Path file, Notebook notebook) {
    try {
      NotebookFile.save(file, notebook);
    } catch (IOException exception) {
      throw new AssertionError("cannot write " + file, exception);
    }
  }
}
