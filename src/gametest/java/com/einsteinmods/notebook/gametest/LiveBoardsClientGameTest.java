package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.NO_MOVE;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.SETTLE_TICKS;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.WIDE_COLUMNS;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.addCard;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.cardTitles;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.check;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkButtonsFit;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkShown;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.click;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.drag;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.extractCost;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.fullNotebook;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.guiPoint;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.moveTo;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.newBoard;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.notebookScreen;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.openFromPauseMenu;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.point;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.report;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.showInSpanish;

import com.einsteinmods.notebook.client.CardEditScreen;
import com.einsteinmods.notebook.client.LiveMembersScreen;
import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.PaperCheckbox;
import com.einsteinmods.notebook.client.PeoplePickerScreen;
import com.einsteinmods.notebook.client.SettingsScreen;
import com.einsteinmods.notebook.client.ShareScreen;
import com.einsteinmods.notebook.client.TextPromptScreen;
import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.LiveCard;
import com.einsteinmods.notebook.core.LiveColumn;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveJson;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveMessages;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.SettingsFile;
import com.einsteinmods.notebook.core.StoragePaths;
import com.einsteinmods.notebook.core.StoredBoard;
import com.einsteinmods.notebook.core.Subtask;
import com.einsteinmods.notebook.network.LiveRequestPayload;
import com.einsteinmods.notebook.network.LiveUpdatePayload;
import com.einsteinmods.notebook.network.NotebookNetworking;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;

/**
 * Live boards end to end in singleplayer, over the real network path (payloads, codecs, Fabric's
 * splitting) and the integrated server.
 *
 * <p>First as the owner: a board of the notebook is shared in real time (it leaves the notebook
 * file only once the server has it), edited, changed by someone else, and taken back. Then as a
 * guest: a world whose save already holds two boards of "Alex", one to edit and one only to look
 * at; Alex, played on the server by a fake player, changes them while this player drags, edits and
 * reads. Last, a 500-card board: how long it takes to open and what a frame costs, next to the same
 * board in the notebook.
 */
public final class LiveBoardsClientGameTest implements FabricClientGameTest {
  static final UUID ALEX = new UUID(7, 7);
  private static final String SHARED = "alexs-board";
  private static final String LOOKED = "alexs-other";
  private static final String REAL_TIME_KEY = "notebook.live.mode.live";
  private static final String SHARE_KEY = "notebook.share";
  private static final String STOP_KEY = "notebook.live.stop";
  private static final String LEAVE_KEY = "notebook.live.leave";
  private static final String DELETE_BOARD_KEY = "notebook.board.delete";
  private static final String EDIT_BOARD_KEY = "notebook.board.edit";
  private static final String SAVE_KEY = "notebook.save";
  private static final String YES_KEY = "gui.yes";
  private static final byte[] NOTHING = new byte[0];
  private static final double NANOS_PER_MILLI = 1e6;
  private static final double SCROLL_DOWN = -5.0;

  @Override
  public void runTest(ClientGameTestContext context) {
    if (DemoGifsClientGameTest.recording()) {
      return;
    }
    TestWorldSave save;
    UUID self;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      save = world.getWorldSave();
      self = context.computeOnClient(client -> client.player.getUUID());
      checkOwner(context, world, save, self);
      LivePlacesChecks.owner(context);
      LivePhotosChecks.owner(context, save);
    }
    seed(save, self);
    try (TestSingleplayerContext world = save.open()) {
      world.getConnection().waitForChunksRender();
      checkGuest(context, world, self);
      LivePlacesChecks.guest(context, world);
      LivePhotosChecks.guest(context, world, save);
    }
    LivePhotosChecks.closed(save);
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      measureFullBoard(context);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // The owner.

  private static void checkOwner(
      ClientGameTestContext context, TestSingleplayerContext world, TestWorldSave save, UUID self) {
    Path file = NotebookClientGameTest.ownFile(context, save);
    openFromPauseMenu(context);
    newBoard(context, "Mine");
    newBoard(context, "Base");
    addCard(context, 0, "Iron farm");
    Board before =
        context.computeOnClient(client -> notebookScreen(client).shownNotebook().boards().get(1));

    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(ShareScreen.class);
    context.clickScreenButton(REAL_TIME_KEY);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-share-screen");
    showInSpanish(context, "notebook-live-share-screen-spanish");
    checkButtonsFit(context);
    checkChoosing(context, world);
    context.clickScreenButton(SHARE_KEY);
    context.waitForScreen(NotebookScreen.class);
    waitForLive(context, before::equals);

    checkShown(
        context,
        screen -> screen.shownNotebook().boards().stream().map(Board::title).toList(),
        List.of("Mine"),
        "the board left the notebook");
    checkShown(context, NotebookScreen::liveBoards, List.of("Base"), "and is listed as live");
    check(context, titles(file), List.of("Mine"), "the notebook file no longer has it");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-owner");
    checkButtonsFit(context);

    // Edited like any board: a new card, a card dragged, a card renamed.
    addCard(context, 0, "Portal");
    int[] from = guiPoint(context, screen -> screen.cardCentre(0, 0));
    drag(
        context,
        from,
        new int[] {guiPoint(context, screen -> screen.addCardButton(1))[0], from[1]});
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.getInput().typeChars("!");
    context.clickScreenButton(SAVE_KEY);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
    Board edited = live(context);
    check(context, cardTitles(edited, 0), List.of("Portal!"), "the card was renamed");
    check(context, cardTitles(edited, 1), List.of("Iron farm"), "the card was dragged");
    // Looking elsewhere and back asks the server for the board: it has the same one.
    click(context, guiPoint(context, screen -> screen.boardRow(0)));
    checkShown(context, NotebookScreen::shownBoard, 0, "the private board is shown");
    click(context, guiPoint(context, screen -> screen.liveBoardRow(0)));
    waitForLive(context, edited::equals);

    // A change this client did not expect (the same player's, from nowhere): it asks for all.
    String board = boardId(context);
    asPlayer(
        world, self, new LiveRequest.Change(board, 9_999, new BoardChange.RenameBoard("Camp", "")));
    waitForLive(context, shown -> shown.title().equals("Camp"));

    // Its icon changes while its name is being edited here: both changes stay.
    context.clickScreenButton(EDIT_BOARD_KEY);
    context.waitForScreen(TextPromptScreen.class);
    asPlayer(
        world,
        self,
        new LiveRequest.Change(
            board, 9_998, new BoardChange.RenameBoard("Camp", "minecraft:chest")));
    context.waitTicks(SETTLE_TICKS * 2);
    context.getInput().typeChars("!");
    context.clickScreenButton("gui.done");
    waitForLive(
        context, shown -> shown.title().endsWith("!") && shown.icon().equals("minecraft:chest"));
    // Shown here at once: the server must have it before the next change.
    context.waitTicks(SETTLE_TICKS * 2);
    asPlayer(
        world, self, new LiveRequest.Change(board, 9_997, new BoardChange.RenameBoard("Camp", "")));
    waitForLive(context, shown -> shown.title().equals("Camp") && shown.icon().isEmpty());

    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(LiveMembersScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-members-alone");
    // With guests, as the server would tell it.
    context.runOnClient(
        client ->
            NotebookClient.receiveLive(
                client,
                new LiveUpdatePayload(
                    LiveMessages.write(
                        new LiveUpdate.Members(
                            board,
                            List.of(
                                new LiveUpdate.Member(ALEX, "Alex", LiveRole.EDIT, false),
                                new LiveUpdate.Member(
                                    new UUID(1, 1), "Bea", LiveRole.VIEW, true)))),
                    NOTHING)));
    context.waitTicks(SETTLE_TICKS);
    check(
        context,
        context.computeOnClient(client -> ((LiveMembersScreen) client.gui.screen()).shownNames()),
        List.of("Alex", "Bea (invited)"),
        "members and invited players are listed");
    context.takeScreenshot("notebook-live-members");
    checkButtonsFit(context);
    // Someone opening the board changes nothing here: the list and the focus stay as they are.
    context.runOnClient(
        client -> {
          Object first = client.gui.screen().children().getFirst();
          NotebookClient.receiveLive(
              client,
              new LiveUpdatePayload(
                  LiveMessages.write(new LiveUpdate.Looking(board, ALEX, true)), NOTHING));
          if (client.gui.screen().children().getFirst() != first) {
            throw new AssertionError("the members screen was rebuilt");
          }
        });

    // A notebook with no room for it: the board stays shared.
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    Notebook roomy = context.computeOnClient(client -> notebookScreen(client).shownNotebook());
    context.runOnClient(
        client -> {
          Notebook full = roomy;
          while (full.canAddBoard()) {
            full = full.withBoardAdded("Filler");
          }
          notebookScreen(client).replaceNotebook(full);
        });
    stopSharing(context);
    context.waitTicks(SETTLE_TICKS * 2);
    checkShown(context, NotebookScreen::liveBoards, List.of("Camp"), "no room: still shared");
    context.takeScreenshot("notebook-live-stop-no-room");
    context.runOnClient(client -> notebookScreen(client).replaceNotebook(roomy));

    stopSharing(context);
    context.waitFor(client -> notebookScreen(client).liveBoards().isEmpty());
    context.waitTicks(SETTLE_TICKS);
    Notebook back = context.computeOnClient(client -> notebookScreen(client).shownNotebook());
    check(
        context,
        back.boards().stream().map(Board::title).toList(),
        List.of("Mine", "Camp"),
        "the board is back in the notebook");
    check(context, back.boards().get(1), edited.withLook("Camp", ""), "with its latest content");
    check(context, titles(file), List.of("Mine", "Camp"), "and saved");
    checkShown(context, NotebookScreen::shownBoard, 1, "and shown");
    context.takeScreenshot("notebook-live-stopped");

    // The server gives back a board nobody asked for (or the same one twice): not taken.
    context.runOnClient(
        client ->
            NotebookClient.receiveLive(
                client,
                new LiveUpdatePayload(
                    LiveMessages.write(new LiveUpdate.Final(board)),
                    LiveJson.write(alexsBoard("Twice")))));
    checkShown(context, NotebookScreen::shownNotebook, back, "taken back once");
    checkPressWhileTheBoardChanges(context, back);
    checkDeletingAnotherBoardMeanwhile(context, file);
    closeNotebook(context);
  }

  /** "Mine" becomes live while the player is asked whether to delete "Camp", the one after it. */
  private static void checkDeletingAnotherBoardMeanwhile(ClientGameTestContext context, Path file) {
    click(context, guiPoint(context, screen -> screen.boardRow(0)));
    int[] camp = guiPoint(context, screen -> screen.boardRow(1));
    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(ShareScreen.class);
    context.clickScreenButton(REAL_TIME_KEY);
    context.clickScreenButton(SHARE_KEY);
    context.runOnClient(client -> fastClick(notebookScreen(client), camp));
    context.clickScreenButton(DELETE_BOARD_KEY);
    context.waitForScreen(ConfirmScreen.class);
    context.waitFor(client -> titles(file).equals(List.of("Camp")));
    context.clickScreenButton(YES_KEY);
    context.waitForScreen(NotebookScreen.class);
    checkShown(
        context,
        screen -> screen.shownNotebook().boards(),
        List.of(),
        "Camp, and only it, is gone");
    checkShown(context, NotebookScreen::liveBoards, List.of("Mine"), "the other is live");
  }

  /**
   * "Mine" goes live, and is shown, while a box of "Camp" is held: letting go ticks nothing. Leaves
   * the notebook as it was.
   */
  private static void checkPressWhileTheBoardChanges(
      ClientGameTestContext context, Notebook before) {
    click(context, guiPoint(context, screen -> screen.boardRow(0)));
    int[] camp = guiPoint(context, screen -> screen.boardRow(1));
    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(ShareScreen.class);
    context.clickScreenButton(REAL_TIME_KEY);
    context.clickScreenButton(SHARE_KEY);
    MouseButtonEvent held =
        context.computeOnClient(
            client -> {
              NotebookScreen screen = notebookScreen(client);
              fastClick(screen, camp);
              int[] box = screen.cardBox(0, 0);
              MouseButtonEvent event =
                  new MouseButtonEvent(
                      box[0], box[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
              screen.mouseClicked(event, false);
              return event;
            });
    waitForLive(context, shown -> shown.title().equals("Mine"));
    context.runOnClient(client -> notebookScreen(client).mouseReleased(held));
    checkShown(
        context,
        screen -> screen.shownNotebook().boards(),
        List.of(before.boards().get(1)),
        "the held box of the other board was not ticked");
    stopSharing(context);
    context.waitFor(client -> notebookScreen(client).liveBoards().isEmpty());
    context.runOnClient(client -> notebookScreen(client).replaceNotebook(before));
    context.waitTicks(SETTLE_TICKS);
  }

  /** A click with no time for the server to answer before the next one. */
  private static void fastClick(NotebookScreen screen, int[] gui) {
    MouseButtonEvent event =
        new MouseButtonEvent(
            gui[0], gui[1], new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
    screen.mouseClicked(event, false);
    screen.mouseReleased(event);
  }

  static void stopSharing(ClientGameTestContext context) {
    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(LiveMembersScreen.class);
    context.clickScreenButton(STOP_KEY);
    context.waitForScreen(ConfirmScreen.class);
    context.clickScreenButton(YES_KEY);
    context.waitForScreen(NotebookScreen.class);
  }

  // ---------------------------------------------------------------------------------------------
  // The guest.

  private static LiveContent alexsBoard(String title) {
    return new LiveContent(
        title,
        "",
        List.of(
            new LiveColumn(
                "todo",
                "To do",
                List.of(
                    new LiveCard("one", new Card("Gold farm", "", false)),
                    new LiveCard("two", new Card("Beacon", "", false)))),
            new LiveColumn("done", "Done", List.of())),
        List.of());
  }

  /**
   * Adds to a save two boards, a list of places and an album of Alex's this player is on. What it
   * held (this player's album) stays.
   */
  private static void seed(TestWorldSave save, UUID self) {
    Path path = save.getSaveDirectory().resolve("data/notebook/live_boards.dat");
    CompoundTag data;
    try {
      data = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + path, exception);
    }
    ListTag kept = data.getListOrEmpty("boards");
    ListTag boards = new ListTag();
    kept.removeIf(
        board ->
            StoredBoard.read(board.asByteArray().orElseThrow())
                .filter(stored -> stored.content().kind() == LiveKind.PHOTOS)
                .isEmpty());
    for (LiveRole role : List.of(LiveRole.EDIT, LiveRole.VIEW)) {
      boolean edits = role == LiveRole.EDIT;
      StoredBoard board =
          new StoredBoard(
              edits ? SHARED : LOOKED,
              ALEX,
              "Alex",
              List.of(new LiveUpdate.Member(self, "Me", role, false)),
              3,
              alexsBoard(edits ? "Village" : "Plans"));
      boards.add(new ByteArrayTag(board.write()));
    }
    boards.add(
        new ByteArrayTag(
            new StoredBoard(
                    LivePlacesChecks.LIST,
                    ALEX,
                    "Alex",
                    List.of(new LiveUpdate.Member(self, "Me", LiveRole.EDIT, false)),
                    1,
                    LivePlacesChecks.alexsList())
                .write()));
    boards.add(
        new ByteArrayTag(
            new StoredBoard(
                    LivePhotosChecks.ALBUM,
                    ALEX,
                    "Alex",
                    List.of(new LiveUpdate.Member(self, "Me", LiveRole.EDIT, false)),
                    1,
                    LivePhotosChecks.alexsAlbum())
                .write()));
    LivePhotosChecks.writeAlexsPhoto(save);
    boards.addAll(kept);
    data.put("boards", boards);
    try {
      NbtIo.writeCompressed(data, path);
    } catch (IOException exception) {
      throw new AssertionError("cannot write " + path, exception);
    }
  }

  private static void checkGuest(
      ClientGameTestContext context, TestSingleplayerContext world, UUID self) {
    openFromPauseMenu(context);
    checkShown(
        context,
        NotebookScreen::liveBoards,
        List.of("Village", "Plans"),
        "Alex's boards are listed though Alex is away");
    click(context, guiPoint(context, screen -> screen.liveBoardRow(0)));
    waitForLive(context, alexsBoard("Village").board()::equals);
    checkShown(context, NotebookScreen::boardEditable, true, "this one can be edited");

    // Alex's face: away, then looking, away again on closing the board, and back.
    waitForFaces(context, List.of(List.of("Alex is not looking now")));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-face-away");
    asPlayer(world, ALEX, new LiveRequest.View(SHARED));
    waitForFaces(context, List.of(List.of("Alex is looking at this board")));
    asPlayer(world, ALEX, new LiveRequest.Unview());
    waitForFaces(context, List.of(List.of("Alex is not looking now")));
    asPlayer(world, ALEX, new LiveRequest.View(SHARED));
    waitForFaces(context, List.of(List.of("Alex is looking at this board")));
    moveTo(context, guiPoint(context, screen -> screen.faceCentre(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-face-looking");

    checkCursors(context, world);

    // Alex moves a card: it moves here, and Alex's mouse with it.
    asPlayer(world, ALEX, change(SHARED, new BoardChange.MoveCard("two", "done", "")));
    waitForLive(context, board -> cardTitles(board, 1).equals(List.of("Beacon")));
    checkCursorOn(context, 1, 0);

    // Both change different things at once: the same board for everyone.
    asPlayer(world, ALEX, change(SHARED, new BoardChange.RenameColumn("done", "Built")));
    addCard(context, 0, "Well");
    waitForLive(
        context,
        board ->
            board.columns().get(1).title().equals("Built")
                && cardTitles(board, 0).equals(List.of("Gold farm", "Well")));

    // Ticked from the board, here and by Alex.
    click(context, guiPoint(context, screen -> screen.cardBox(0, 1)));
    waitForLive(context, board -> board.columns().getFirst().cards().get(1).done());
    asPlayer(world, ALEX, change(SHARED, new BoardChange.TickCard("one", true)));
    waitForLive(context, board -> board.columns().getFirst().cards().getFirst().done());

    // Alex edits a card: it says so here, and it opens only to be read.
    asPlayer(world, ALEX, new LiveRequest.Edit(SHARED, "one"));
    context.waitFor(client -> !notebookScreen(client).cardEditor(0, 0).isEmpty());
    checkShown(context, screen -> screen.cardEditor(0, 0), "Alex is editing", "who is editing");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-someone-editing");
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-card-read-only");
    context.getInput().typeChars("x");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    asPlayer(
        world,
        ALEX,
        change(SHARED, new BoardChange.ReplaceCard("one", new Card("Gold", "", true), null)));
    waitForLive(context, board -> cardTitles(board, 0).equals(List.of("Gold", "Well")));
    checkShown(context, screen -> screen.cardEditor(0, 0), "", "nobody edits it any more");

    // A drag follows its card when Alex moves it, and ends when Alex deletes it.
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTick();
    moveTo(context, guiPoint(context, screen -> screen.addCardButton(1)));
    checkShown(context, NotebookScreen::draggingNow, true, "dragging");
    asPlayer(world, ALEX, change(SHARED, new BoardChange.MoveCard("one", "done", "")));
    waitForLive(context, board -> cardTitles(board, 1).equals(List.of("Beacon", "Gold")));
    checkShown(context, NotebookScreen::draggingNow, true, "still dragging the moved card");
    context.takeScreenshot("notebook-live-drag-during-change");
    asPlayer(world, ALEX, change(SHARED, new BoardChange.DeleteCard("one")));
    waitForLive(context, board -> cardTitles(board, 1).equals(List.of("Beacon")));
    checkShown(context, NotebookScreen::draggingNow, false, "the drag ended with its card");
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(SETTLE_TICKS);

    // This player edits a card; the server holds it for them, and frees it when the notebook is
    // closed any other way than its own buttons (as death or a portal does).
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.setScreen(() -> null);
    context.waitTicks(SETTLE_TICKS);
    openFromPauseMenu(context);
    waitForLive(context, board -> cardTitles(board, 0).equals(List.of("Well")));

    checkFastClicks(context, world);
    checkRefusedSave(context, world);
    checkAssigning(context, world, self);
    checkViewOnly(context, world);

    // Alex takes this player out while a card is open: nothing typed is lost from sight.
    click(context, guiPoint(context, screen -> screen.liveBoardRow(0)));
    waitForLive(context, board -> board.title().equals("Village"));
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.getInput().typeChars(" half written");
    asPlayer(world, ALEX, new LiveRequest.Remove(SHARED, self));
    context.waitFor(client -> ((CardEditScreen) client.gui.screen()).savingStopped());
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-removed-while-editing");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    checkShown(context, NotebookScreen::liveBoards, List.of("Plans"), "the board is gone");

    click(context, guiPoint(context, screen -> screen.liveBoardRow(0)));
    waitForLive(context, board -> board.title().equals("Plans"));
    context.clickScreenButton(LEAVE_KEY);
    context.waitForScreen(ConfirmScreen.class);
    context.clickScreenButton(YES_KEY);
    context.waitForScreen(NotebookScreen.class);
    context.waitFor(client -> notebookScreen(client).liveBoards().isEmpty());
    closeNotebook(context);
    checkInvitation(context, world, self);
  }

  /** Alex's mouse on this screen, and this player's as Alex is told it. */
  private static void checkCursors(ClientGameTestContext context, TestSingleplayerContext world) {
    asPlayer(world, ALEX, new LiveRequest.Point(new Pointer("todo", "one", false, 20, 3)));
    context.waitFor(client -> notebookScreen(client).cursorOf(ALEX) != null);
    checkCursorOn(context, 0, 0);
    asPlayer(world, ALEX, new LiveRequest.Point(new Pointer("todo", "two", false, 62, 3)));
    context.waitTicks(SETTLE_TICKS * 2);
    checkCursorOn(context, 0, 1);

    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitFor(client -> notebookScreen(client).ownPointer().card().equals("one"));
    context.takeScreenshot("notebook-live-cursor");
    switchCursors(context, "notebook.live.cursors.on");
    context.takeScreenshot("notebook-live-cursor-hidden");
    check(context, cursorsShownNextTime(context), false, "hiding the mice is remembered");
    switchCursors(context, "notebook.live.cursors.off");
    check(context, cursorsShownNextTime(context), true, "and showing them again");

    // A dialog over the board: this player's mouse is not on it.
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitFor(client -> notebookScreen(client).ownPointer().card().equals("one"));
    NotebookScreen notebook = context.computeOnClient(client -> notebookScreen(client));
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    check(context, context.computeOnClient(client -> notebook.ownPointer().away()), true, "away");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    checkCursorOn(context, 0, 1);

    // It goes with Alex, who comes back without it until it moves.
    asPlayer(world, ALEX, new LiveRequest.Unview());
    context.waitFor(client -> notebookScreen(client).cursorOf(ALEX) == null);
    asPlayer(world, ALEX, new LiveRequest.View(SHARED));
    asPlayer(world, ALEX, new LiveRequest.Point(new Pointer("todo", "two", false, 62, 3)));
    context.waitFor(client -> notebookScreen(client).cursorOf(ALEX) != null);
  }

  /** Shows or hides the others' mice from the notebook's settings. */
  private static void switchCursors(ClientGameTestContext context, String key) {
    context.clickScreenButton("notebook.settings");
    context.waitForScreen(SettingsScreen.class);
    context.clickScreenButton(key);
    context.clickScreenButton("gui.done");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  /** The choice as the settings file has it: what the next game session starts with. */
  private static boolean cursorsShownNextTime(ClientGameTestContext context) {
    Path file =
        context.computeOnClient(
            client -> client.gameDirectory.toPath().resolve(StoragePaths.SETTINGS_FILE));
    try {
      return SettingsFile.load(file).liveCursors();
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }

  /** Alex's mouse is over a card of this screen. */
  private static void checkCursorOn(ClientGameTestContext context, int column, int card) {
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          int[] mouse = Objects.requireNonNull(screen.cursorOf(ALEX));
          int[] centre = screen.cardCentre(column, card);
          if (Math.abs(mouse[0] - centre[0]) > 62 || Math.abs(mouse[1] - centre[1]) > 12) {
            throw new AssertionError(
                "the mouse is at "
                    + mouse[0]
                    + ","
                    + mouse[1]
                    + ", the card at "
                    + centre[0]
                    + ","
                    + centre[1]);
          }
        });
  }

  /** Clicking a card twice, or two cards, at once: the one that opens is really this player's. */
  private static void checkFastClicks(
      ClientGameTestContext context, TestSingleplayerContext world) {
    int[] well = guiPoint(context, screen -> screen.cardCentre(0, 0));
    int[] beacon = guiPoint(context, screen -> screen.cardCentre(1, 0));
    context.runOnClient(
        client -> {
          fastClick(notebookScreen(client), well);
          fastClick(notebookScreen(client), well);
        });
    saveTyped(context, "2");
    waitForLive(context, board -> cardTitles(board, 0).equals(List.of("Well2")));
    context.runOnClient(
        client -> {
          fastClick(notebookScreen(client), well);
          fastClick(notebookScreen(client), beacon);
        });
    saveTyped(context, "2");
    waitForLive(context, board -> cardTitles(board, 1).equals(List.of("Beacon2")));
    // And nothing stays taken.
    asPlayer(world, ALEX, new LiveRequest.Edit(SHARED, "two"));
    context.waitFor(client -> !notebookScreen(client).cardEditor(1, 0).isEmpty());
    asPlayer(world, ALEX, new LiveRequest.EndEdit(SHARED, "two"));
    context.waitFor(client -> notebookScreen(client).cardEditor(1, 0).isEmpty());
  }

  private static void saveTyped(ClientGameTestContext context, String more) {
    context.waitForScreen(CardEditScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.getInput().typeChars(more);
    context.clickScreenButton(SAVE_KEY);
    context.waitForScreen(NotebookScreen.class);
  }

  /** The server says no to a save: the text is still in its editor, and can be saved later. */
  private static void checkRefusedSave(
      ClientGameTestContext context, TestSingleplayerContext world) {
    click(context, guiPoint(context, screen -> screen.cardCentre(1, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.getInput().typeChars("3");
    asPlayer(world, ALEX, new LiveRequest.Stop(SHARED));
    context.clickScreenButton(SAVE_KEY);
    context.waitFor(
        client -> client.gui.screen() instanceof CardEditScreen editor && editor.refusal() != null);
    check(
        context,
        context.computeOnClient(client -> ((CardEditScreen) client.gui.screen()).typedTitle()),
        "Beacon23",
        "what was typed is still there");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-save-refused");
    asPlayer(world, ALEX, new LiveRequest.StopFailed(SHARED));
    context.clickScreenButton(SAVE_KEY);
    context.waitForScreen(NotebookScreen.class);
    waitForLive(context, board -> cardTitles(board, 1).equals(List.of("Beacon23")));
  }

  /**
   * This player gives a card to both and a subtask to Alex; Alex gives a card to this player and to
   * someone who is not on the board, whom nobody sees; and whoever leaves is no longer shown.
   */
  private static void checkAssigning(
      ClientGameTestContext context, TestSingleplayerContext world, UUID self) {
    String me = context.computeOnClient(client -> client.player.getGameProfile().name()) + " (you)";
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.clickScreenButton("notebook.people.give");
    context.waitForScreen(PeoplePickerScreen.class);
    check(
        context,
        context.computeOnClient(client -> ((PeoplePickerScreen) client.gui.screen()).shownNames()),
        List.of(me, "Alex"),
        "everyone on the board, this player first");
    clickPerson(context, 0);
    clickPerson(context, 1);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-assign-picker");
    checkButtonsFit(context);
    context.clickScreenButton("gui.done");
    context.waitForScreen(CardEditScreen.class);
    context.clickScreenButton("notebook.subtask.add");
    context.getInput().typeChars("Dig a hole");
    click(context, point(context, CardEditScreen.class, editor -> editor.subtaskPerson(0)));
    context.waitForScreen(PeoplePickerScreen.class);
    clickPerson(context, 1);
    context.waitForScreen(CardEditScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-assign-editor");
    checkButtonsFit(context);
    context.clickScreenButton(SAVE_KEY);
    context.waitForScreen(NotebookScreen.class);
    checkShown(context, screen -> screen.cardPeople(0, 0), List.of(me, "Alex"), "on the card");
    checkShown(context, screen -> screen.subtaskPeople(0, 0), List.of("Alex"), "on the subtask");

    UUID stranger = new UUID(5, 5);
    Card given =
        new Card(
            "Beacon",
            "",
            false,
            null,
            "minecraft:beacon",
            List.of(
                new Subtask("Kill the wither", false, stranger), new Subtask("Mine", false, self)),
            "",
            List.of(stranger, self));
    asPlayer(world, ALEX, new LiveRequest.Edit(SHARED, "two"));
    asPlayer(world, ALEX, change(SHARED, new BoardChange.ReplaceCard("two", given, null)));
    waitForLive(context, board -> cardTitles(board, 1).equals(List.of("Beacon")));
    checkShown(context, screen -> screen.cardPeople(1, 0), List.of(me), "strangers are not shown");
    checkShown(context, screen -> screen.cardPeopleLabel(1, 0), me, "one person: the name");
    checkShown(context, screen -> screen.subtaskPeople(1, 0), List.of("", me), "nor on subtasks");
    moveTo(context, guiPoint(context, screen -> screen.cardFace(0, 0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-assign-board");

    asPlayer(world, ALEX, new LiveRequest.Edit(SHARED, "two"));
    context.waitFor(client -> !notebookScreen(client).cardEditor(1, 0).isEmpty());
    click(context, guiPoint(context, screen -> screen.cardCentre(1, 0)));
    context.waitForScreen(CardEditScreen.class);
    click(context, point(context, CardEditScreen.class, editor -> editor.subtaskPerson(1)));
    check(
        context,
        context.computeOnClient(client -> client.gui.screen() instanceof CardEditScreen),
        true,
        "a card only to read is given to nobody else");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-assign-read-only");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    asPlayer(world, ALEX, new LiveRequest.EndEdit(SHARED, "two"));

    // Alex is no longer on the board, as the server would tell it.
    context.runOnClient(
        client ->
            receive(
                client,
                new LiveUpdate.Faces(SHARED, List.of(new LiveUpdate.Face(self, "Me", true)))));
    checkShown(context, screen -> screen.cardPeople(0, 0), List.of("Me (you)"), "Alex left");
    checkShown(context, screen -> screen.subtaskPeople(0, 0), List.of(""), "also the subtask");
  }

  private static void clickPerson(ClientGameTestContext context, int row) {
    click(context, point(context, PeoplePickerScreen.class, picker -> picker.rowCentre(row)));
  }

  /**
   * Alex invites again: nothing shows up until the chat button is pressed, if Alex is not hidden.
   */
  private static void checkInvitation(
      ClientGameTestContext context, TestSingleplayerContext world, UUID self) {
    LiveRequest invite =
        new LiveRequest.SetGuest(LOOKED, new LiveRequest.Guest(self, LiveRole.EDIT));
    context.runOnClient(client -> client.getPlayerSocialManager().hidePlayer(ALEX));
    asPlayer(world, ALEX, invite);
    context.waitTicks(SETTLE_TICKS * 2);
    check(
        context,
        context.computeOnClient(client -> NotebookClient.lastInvitation()),
        0,
        "an invitation from a hidden player is dropped");
    context.runOnClient(client -> client.getPlayerSocialManager().showPlayer(ALEX));
    asPlayer(world, ALEX, invite);
    context.waitFor(client -> NotebookClient.lastInvitation() != 0);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-invitation");
    openFromPauseMenu(context);
    checkShown(context, NotebookScreen::liveBoards, List.of(), "not listed before accepting");
    closeNotebook(context);
    context.runOnClient(
        client ->
            client.player.connection.sendCommand(
                "handynotebook join " + NotebookClient.lastInvitation()));
    context.waitTicks(SETTLE_TICKS * 2);
    openFromPauseMenu(context);
    waitForLive(context, board -> board.title().equals("Plans"));
    checkShown(context, NotebookScreen::boardEditable, true, "with the permission offered");
    closeNotebook(context);
  }

  private static void checkViewOnly(ClientGameTestContext context, TestSingleplayerContext world) {
    click(context, guiPoint(context, screen -> screen.liveBoardRow(1)));
    Board plans = alexsBoard("Plans").board();
    waitForLive(context, plans::equals);
    checkShown(context, NotebookScreen::boardEditable, false, "this one is only to look at");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-view-only");
    click(context, guiPoint(context, screen -> screen.addCardButton(0)));
    check(
        context,
        context.computeOnClient(client -> client.gui.screen() instanceof NotebookScreen),
        true,
        "Add card does nothing");
    int[] from = guiPoint(context, screen -> screen.cardCentre(0, 0));
    drag(
        context,
        from,
        new int[] {guiPoint(context, screen -> screen.addCardButton(1))[0], from[1]});
    context.waitForScreen(CardEditScreen.class);
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    // A modified client sends a change anyway: the server refuses it.
    context.runOnClient(
        client ->
            ClientPlayNetworking.send(
                new LiveRequestPayload(
                    LiveMessages.write(change(LOOKED, new BoardChange.DeleteCard("one"))),
                    NOTHING)));
    context.waitTicks(SETTLE_TICKS * 2);
    asPlayer(world, ALEX, new LiveRequest.View(LOOKED));
    asPlayer(world, ALEX, change(LOOKED, new BoardChange.RenameBoard("Plans", "")));
    context.waitTicks(SETTLE_TICKS);
    check(context, live(context), plans, "nothing changed");
    checkPinned(context, world);
  }

  /** A shared card on the game screen follows what Alex does with it, the notebook closed. */
  private static void checkPinned(ClientGameTestContext context, TestSingleplayerContext world) {
    click(context, guiPoint(context, screen -> screen.cardPin(0, 1)));
    context.waitFor(client -> NotebookClient.pinBounds(client).length == 1);
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-shared-board");
    closeNotebook(context);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-shared-game");
    int height = context.computeOnClient(client -> NotebookClient.pinBounds(client)[0][3]);
    Card changed =
        new Card(
            "Beacon",
            "",
            false,
            null,
            "minecraft:beacon",
            List.of(new Subtask("Iron", true), new Subtask("Nether star", false)));
    asPlayer(world, ALEX, new LiveRequest.Edit(LOOKED, "two"));
    asPlayer(world, ALEX, change(LOOKED, new BoardChange.ReplaceCard("two", changed, null)));
    context.waitFor(
        client -> {
          int[][] pins = NotebookClient.pinBounds(client);
          return pins.length == 1 && pins[0][3] > height;
        });
    context.takeScreenshot("notebook-pins-shared-changed");
    asPlayer(world, ALEX, change(LOOKED, new BoardChange.DeleteCard("two")));
    context.waitFor(client -> NotebookClient.pinBounds(client).length == 0);
    openFromPauseMenu(context);
  }

  // ---------------------------------------------------------------------------------------------
  // The cost.

  private static void measureFullBoard(ClientGameTestContext context) {
    openFromPauseMenu(context);
    Notebook full = fullNotebook(WIDE_COLUMNS);
    context.runOnClient(client -> notebookScreen(client).replaceNotebook(full));
    context.waitTicks(SETTLE_TICKS);
    measureFrame(context, "private board of 500 cards");
    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(ShareScreen.class);
    context.clickScreenButton(REAL_TIME_KEY);
    context.clickScreenButton(SHARE_KEY);
    context.waitForScreen(NotebookScreen.class);
    waitForLive(context, full.boards().getFirst()::equals);
    context.waitTicks(SETTLE_TICKS);
    measureFrame(context, "live board of 500 cards");
    checkManyFaces(context);
    measureCursors(context);
    giveEveryCard(context);
    measureFrame(context, "live board of 500 cards, all given to 5 people");
    context.takeScreenshot("notebook-assign-500-cards");
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          int runs = 200;
          long start = System.nanoTime();
          for (int run = 0; run < runs; run++) {
            screen.layOutAgain();
          }
          report(
              "live board of 500 cards: laid out again after a change in %.2f ms",
              (System.nanoTime() - start) / NANOS_PER_MILLI / runs);
        });
    context.takeScreenshot("notebook-live-500-cards");
    closeNotebook(context);
  }

  /** The same board, as the server would send it with every card and subtask given to someone. */
  private static void giveEveryCard(ClientGameTestContext context) {
    String board = boardId(context);
    List<UUID> people = new ArrayList<>();
    for (int index = 0; index < 5; index++) {
      people.add(new UUID(9, index));
    }
    List<Column> columns = new ArrayList<>();
    for (Column column : live(context).columns()) {
      List<Card> cards = new ArrayList<>();
      for (Card card : column.cards()) {
        List<Subtask> subtasks = new ArrayList<>();
        for (Subtask subtask : card.subtasks()) {
          subtasks.add(
              new Subtask(
                  subtask.text(), subtask.done(), people.get(subtasks.size() % people.size())));
        }
        cards.add(
            new Card(
                card.title(),
                card.text(),
                card.done(),
                card.color(),
                card.icon(),
                subtasks,
                "",
                people));
      }
      columns.add(new Column(column.title(), cards));
    }
    LiveContent content = LiveContent.of(new Board("Full board", columns), List.of());
    byte[] bytes = LiveJson.write(content);
    report("live board of 500 cards, all given to 5 people: %d bytes", bytes.length);
    context.runOnClient(
        client ->
            NotebookClient.receiveLive(
                client,
                new LiveUpdatePayload(
                    LiveMessages.write(new LiveUpdate.Snapshot(board, 1, Map.of())), bytes)));
    checkShown(context, screen -> screen.cardPeopleLabel(0, 0), "+2", "three faces and the rest");
  }

  /** Ten others on the board, as the server would tell it: some fit, the rest are counted. */
  private static void checkManyFaces(ClientGameTestContext context) {
    String board = boardId(context);
    int others = 10;
    context.runOnClient(
        client -> {
          List<LiveUpdate.Face> faces = new ArrayList<>();
          faces.add(new LiveUpdate.Face(client.player.getUUID(), "Me", true));
          for (int index = 0; index < others; index++) {
            faces.add(
                new LiveUpdate.Face(new UUID(9, index), "Friend " + index, index >= others - 2));
          }
          NotebookClient.receiveLive(
              client,
              new LiveUpdatePayload(
                  LiveMessages.write(new LiveUpdate.Faces(board, faces)), NOTHING));
        });
    List<List<String>> texts =
        context.computeOnClient(client -> notebookScreen(client).faceTexts());
    check(
        context,
        texts.stream().mapToInt(List::size).sum(),
        others,
        "everyone but this player, by face or by name");
    check(context, texts.getLast().size() > 1, true, "those that do not fit are counted");
    check(
        context,
        texts.stream().flatMap(List::stream).limit(2).toList(),
        List.of("Friend 8 is looking at this board", "Friend 9 is looking at this board"),
        "who is looking comes first");
    moveTo(context, guiPoint(context, screen -> screen.faceCentre(texts.size() - 1)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-many-faces");
    measureFrame(context, "live board of 500 cards with faces");
  }

  /** A frame with the mice of eight others in view, all sliding. */
  private static void measureCursors(ClientGameTestContext context) {
    String board = boardId(context);
    int others = 8;
    context.runOnClient(
        client -> {
          List<LiveUpdate.Face> faces = new ArrayList<>();
          for (int index = 0; index < others; index++) {
            faces.add(new LiveUpdate.Face(new UUID(9, index), "Friend " + index, true));
          }
          receive(client, new LiveUpdate.Faces(board, faces));
        });
    context.waitTicks(SETTLE_TICKS);
    measureFrame(context, "live board of 500 cards with 8 faces");
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitFor(client -> !notebookScreen(client).ownPointer().away());
    context.runOnClient(
        client -> {
          Pointer own = notebookScreen(client).ownPointer();
          for (int round = 0; round < 2; round++) {
            for (int index = 0; index < others; index++) {
              receive(
                  client,
                  new LiveUpdate.Pointed(
                      board,
                      new UUID(9, index),
                      new Pointer(
                          own.column(),
                          own.card(),
                          false,
                          10 + index * 12,
                          5 + index * 9 + round)));
            }
          }
          for (int index = 0; index < others; index++) {
            if (notebookScreen(client).cursorOf(new UUID(9, index)) == null) {
              throw new AssertionError("mouse " + index + " is not on the board");
            }
          }
        });
    measureFrame(context, "live board of 500 cards with 8 faces and 8 mice");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-live-many-cursors");
    checkScrolledColumn(context, board);
  }

  /** In a scrolled column, a mouse where this player's is shows at the same place. */
  private static void checkScrolledColumn(ClientGameTestContext context, String board) {
    int[] at = guiPoint(context, screen -> screen.cardCentre(0, 0));
    Pointer before = context.computeOnClient(client -> notebookScreen(client).ownPointer());
    context.runOnClient(
        client -> notebookScreen(client).mouseScrolled(at[0], at[1], 0.0, SCROLL_DOWN));
    moveTo(context, at);
    context.waitFor(
        client -> {
          Pointer own = notebookScreen(client).ownPointer();
          return !own.away() && !own.card().equals(before.card());
        });
    context.waitTicks(SETTLE_TICKS);
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          UUID friend = new UUID(9, 0);
          receive(client, new LiveUpdate.Pointed(board, friend, screen.ownPointer()));
          int[] mouse = Objects.requireNonNull(screen.cursorOf(friend));
          if (Math.abs(mouse[0] - at[0]) > 1 || Math.abs(mouse[1] - at[1]) > 1) {
            throw new AssertionError(
                "the mouse is at %d,%d instead of %d,%d"
                    .formatted(mouse[0], mouse[1], at[0], at[1]));
          }
        });
  }

  private static void receive(Minecraft client, LiveUpdate update) {
    NotebookClient.receiveLive(client, new LiveUpdatePayload(LiveMessages.write(update), NOTHING));
  }

  private static void waitForFaces(ClientGameTestContext context, List<List<String>> expected) {
    context.waitFor(
        client ->
            client.gui.screen() instanceof NotebookScreen screen
                && screen.faceTexts().equals(expected));
  }

  private static void measureFrame(ClientGameTestContext context, String name) {
    context.runOnClient(
        client -> {
          double[] frame = extractCost(client, notebookScreen(client), NO_MOVE);
          report("%s: frame %.1f µs, %.0f bytes allocated per frame", name, frame[0], frame[1]);
        });
  }

  // ---------------------------------------------------------------------------------------------
  // Helpers.

  private static LiveRequest.Change change(String board, BoardChange change) {
    return new LiveRequest.Change(board, 1, change);
  }

  /**
   * From the share screen in real time, alone: with three more players in the tab list, one or two
   * are chosen, and Share says how many. Leaves the screen as it was, with nobody listed.
   */
  private static void checkChoosing(ClientGameTestContext context, TestSingleplayerContext world) {
    List<GameProfile> others =
        List.of(
            new GameProfile(ALEX, "Alex"),
            new GameProfile(new UUID(7, 8), "Bea"),
            new GameProfile(new UUID(7, 9), "Carlos"));
    world
        .getServer()
        .runOnServer(
            server -> {
              List<ServerPlayer> players = new ArrayList<>();
              for (GameProfile other : others) {
                players.add(FakePlayer.get(server.overworld(), other));
              }
              server
                  .getPlayerList()
                  .broadcastAll(
                      ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(players));
            });
    context.waitTicks(SETTLE_TICKS);
    reopenShare(context);
    clickPlayer(context, 0);
    check(context, shareText(context), "Share (1)", "one person chosen");
    clickPlayer(context, 2);
    check(context, shareText(context), "Share (2)", "two people chosen, not the third");
    context.takeScreenshot("notebook-live-share-chosen");
    showInSpanish(context, "notebook-live-share-chosen-spanish");
    checkButtonsFit(context);
    world
        .getServer()
        .runOnServer(
            server ->
                server
                    .getPlayerList()
                    .broadcastAll(
                        new ClientboundPlayerInfoRemovePacket(
                            others.stream().map(GameProfile::id).toList())));
    context.waitTicks(SETTLE_TICKS);
    reopenShare(context);
    check(context, shareText(context), "Share", "nobody chosen");
  }

  private static void reopenShare(ClientGameTestContext context) {
    context.clickScreenButton("gui.cancel");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
    click(context, guiPoint(context, NotebookScreen::shareBoardButton));
    context.waitForScreen(ShareScreen.class);
    context.clickScreenButton(REAL_TIME_KEY);
    context.waitTicks(SETTLE_TICKS);
  }

  private static void clickPlayer(ClientGameTestContext context, int row) {
    click(
        context,
        context.computeOnClient(
            client -> {
              PaperCheckbox box =
                  client.gui.screen().children().stream()
                      .filter(PaperCheckbox.class::isInstance)
                      .map(PaperCheckbox.class::cast)
                      .filter(each -> each.isVisible())
                      .toList()
                      .get(row);
              return new int[] {box.getX() + 5, box.getY() + box.getHeight() / 2};
            }));
    context.waitTicks(SETTLE_TICKS);
  }

  private static String shareText(ClientGameTestContext context) {
    return context.computeOnClient(client -> ((ShareScreen) client.gui.screen()).sendText());
  }

  /** Sends a request to the integrated server as another player's client would. */
  static void asPlayer(TestSingleplayerContext world, UUID player, LiveRequest request) {
    asPlayer(world, player, request, NOTHING);
  }

  static void asPlayer(
      TestSingleplayerContext world, UUID player, LiveRequest request, byte[] content) {
    world
        .getServer()
        .runOnServer(
            server -> {
              ServerPlayer sender = server.getPlayerList().getPlayer(player);
              if (sender == null) {
                sender = FakePlayer.get(server.overworld(), new GameProfile(player, "Alex"));
              }
              Objects.requireNonNull(NotebookNetworking.liveBoards())
                  .handle(sender, new LiveRequestPayload(LiveMessages.write(request), content));
            });
  }

  /** The id of the only live board listed. */
  private static String boardId(ClientGameTestContext context) {
    List<String> ids = context.computeOnClient(client -> notebookScreen(client).liveBoardIds());
    check(context, ids.size(), 1, "one live board");
    return ids.getFirst();
  }

  private static Board live(ClientGameTestContext context) {
    return context.computeOnClient(client -> notebookScreen(client).shownLiveBoard());
  }

  static void waitForLive(ClientGameTestContext context, Predicate<Board> expected) {
    context.waitFor(
        client ->
            client.gui.screen() instanceof NotebookScreen screen
                && screen.shownLiveBoard() != null
                && expected.test(screen.shownLiveBoard()));
  }

  static List<String> titles(Path file) {
    try {
      return NotebookFile.load(file, Instant.now()).notebook().boards().stream()
          .map(Board::title)
          .toList();
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }

  static void closeNotebook(ClientGameTestContext context) {
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(PauseScreen.class);
    context.setScreen(() -> null);
  }
}
