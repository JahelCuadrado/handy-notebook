package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.SETTLE_TICKS;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.check;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkButtonsFit;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkShown;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.click;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.guiPoint;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.notebookScreen;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.openFromPauseMenu;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.point;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.showInSpanish;

import com.einsteinmods.notebook.client.AlbumPickerScreen;
import com.einsteinmods.notebook.client.LiveMembersScreen;
import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.PhotoScreen;
import com.einsteinmods.notebook.client.ShareScreen;
import com.einsteinmods.notebook.client.TextPromptScreen;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.LiveRequest;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.ConfirmScreen;

/**
 * Shared albums, played in the worlds of {@link LiveBoardsClientGameTest}: as the owner (made, a
 * screenshot taken with the real key and added from the chat, another from the notebook) and, after
 * closing and opening the world, as a guest of Alex's too.
 */
final class LivePhotosChecks {
  /** The album of Alex's the guest's save holds. */
  static final String ALBUM = "alexs-album";

  private static final LivePhoto FIRST =
      new LivePhoto("first", LiveBoardsClientGameTest.ALEX, "Alex", 1_700_000_000_000L);
  private static final String ADD_KEY = "notebook.album.add";
  private static final String PHOTOS = "data/notebook/photos";

  private LivePhotosChecks() {}

  static LiveContent alexsAlbum() {
    return LiveContent.ofPhotos("Holidays", "minecraft:sunflower", List.of(FIRST));
  }

  static void writeAlexsPhoto(TestWorldSave save) {
    Path file = save.getSaveDirectory().resolve(PHOTOS).resolve(ALBUM).resolve("first.jpg");
    try {
      Files.createDirectories(file.getParent());
      Files.write(file, alexsPhoto());
    } catch (IOException exception) {
      throw new AssertionError("cannot write " + file, exception);
    }
  }

  /** Makes an album and leaves one picture in it. */
  static void owner(ClientGameTestContext context, TestWorldSave save) {
    screenshot(context);
    check(context, offer(context), 0, "nothing is offered without an album");
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::photosRow));
    context.waitTicks(SETTLE_TICKS);
    click(context, guiPoint(context, NotebookScreen::newAlbumRow));
    context.waitForScreen(TextPromptScreen.class);
    context.getInput().typeChars("Trip");
    context.clickScreenButton("gui.done");
    context.waitForScreen(ShareScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-album-share");
    showInSpanish(context, "notebook-album-share-spanish");
    checkButtonsFit(context);
    context.clickScreenButton("notebook.share");
    context.waitForScreen(NotebookScreen.class);
    context.waitFor(client -> notebookScreen(client).liveAlbums().equals(List.of("Trip")));
    context.waitTicks(SETTLE_TICKS);
    waitForPhotos(context, 0);
    context.takeScreenshot("notebook-album-empty");
    showInSpanish(context, "notebook-album-empty-spanish");
    checkButtonsFit(context);
    LiveBoardsClientGameTest.closeNotebook(context);

    // Taking one only offers it; the click on the chat adds it, once.
    screenshot(context);
    context.waitFor(client -> NotebookClient.lastPhotoOffer() != 0);
    context.waitTicks(SETTLE_TICKS * 2);
    context.takeScreenshot("notebook-album-offer");
    check(context, files(save), 0L, "a screenshot is never added by itself");
    int offered = offer(context);
    clickOffer(context, offered);
    check(context, offer(context), 0, "a chat button works once");
    clickOffer(context, offered);
    context.waitTicks(SETTLE_TICKS * 4);
    context.takeScreenshot("notebook-album-added");
    check(context, files(save), 1L, "added once");

    // Another, from the player's own.
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::photosRow));
    waitForPhotos(context, 1);
    checkShown(
        context,
        screen -> screen.photoCaption(0).startsWith(me(Minecraft.getInstance())),
        true,
        "signed by its author");
    click(context, guiPoint(context, NotebookScreen::ownPhotosRow));
    openPhoto(context);
    context.takeScreenshot("notebook-album-add");
    showInSpanish(context, "notebook-album-add-spanish");
    checkButtonsFit(context);
    context.clickScreenButton(ADD_KEY);
    pickFirst(context); // Asked even with only one album.
    back(context);
    click(context, guiPoint(context, screen -> screen.liveAlbumRow(0)));
    waitForPhotos(context, 2);

    openPhoto(context);
    context.takeScreenshot("notebook-album-photo");
    showInSpanish(context, "notebook-album-photo-spanish");
    checkButtonsFit(context);
    context.clickScreenButton("notebook.album.delete");
    context.waitForScreen(ConfirmScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-album-delete");
    context.clickScreenButton("gui.yes");
    context.waitForScreen(NotebookScreen.class);
    waitForPhotos(context, 1);
    LiveBoardsClientGameTest.closeNotebook(context);
    checkAutomatic(context);
  }

  /** The world was closed: the owner's album is still there, next to Alex's. */
  static void guest(
      ClientGameTestContext context, TestSingleplayerContext world, TestWorldSave save) {
    check(context, files(save), 2L, "the deleted picture's file went when the world was saved");
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::photosRow));
    context.waitTicks(SETTLE_TICKS);
    checkShown(context, NotebookScreen::liveAlbums, List.of("Holidays", "Trip"), "both albums");
    click(context, guiPoint(context, screen -> screen.liveAlbumRow(1)));
    waitForPhotos(context, 1);
    click(context, guiPoint(context, screen -> screen.liveAlbumRow(0)));
    waitForPhotos(context, 1);

    alexAdds(world, 1);
    waitForPhotos(context, 2);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-album");
    showInSpanish(context, "notebook-album-spanish");
    checkButtonsFit(context);
    LiveBoardsClientGameTest.asPlayer(
        world,
        LiveBoardsClientGameTest.ALEX,
        new LiveRequest.Change(ALBUM, 2, new BoardChange.DeletePhoto(FIRST.id())));
    waitForPhotos(context, 1);

    // Two albums: the player says which.
    click(context, guiPoint(context, NotebookScreen::ownPhotosRow));
    openPhoto(context);
    context.clickScreenButton(ADD_KEY);
    pickFirst(context);
    back(context);
    click(context, guiPoint(context, screen -> screen.liveAlbumRow(0)));
    waitForPhotos(context, 2);
    LiveBoardsClientGameTest.closeNotebook(context);

    // Not looking at it: told in the chat.
    alexAdds(world, 3);
    screenshot(context);
    context.waitFor(client -> NotebookClient.lastPhotoOffer() != 0);
    context.waitTicks(SETTLE_TICKS * 2);
    context.takeScreenshot("notebook-album-news");

    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::photosRow));
    waitForPhotos(context, 3);
    context.clickScreenButton("notebook.live.leave");
    confirm(context, "notebook-album-leave");
    context.waitFor(client -> notebookScreen(client).liveAlbums().equals(List.of("Trip")));
    context.waitTicks(SETTLE_TICKS);
    click(context, guiPoint(context, screen -> screen.liveAlbumRow(0)));
    waitForPhotos(context, 1);
    click(context, guiPoint(context, NotebookScreen::shareAlbumButton));
    context.waitForScreen(LiveMembersScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-album-members");
    checkButtonsFit(context);
    context.clickScreenButton("notebook.live.stop");
    confirm(context, "notebook-album-stop");
    context.waitFor(client -> notebookScreen(client).liveAlbums().isEmpty());
    context.waitTicks(SETTLE_TICKS);
    checkShown(context, screen -> screen.photosShown().size() > 2, true, "back to their own");
    LiveBoardsClientGameTest.closeNotebook(context);
  }

  /** The guest's world was saved and closed: only the pictures of Alex's album are left. */
  static void closed(TestWorldSave save) {
    long left = files(save);
    if (left != 3) {
      throw new AssertionError("pictures of an ended album are deleted; left: " + left);
    }
  }

  private static void pickFirst(ClientGameTestContext context) {
    context.waitForScreen(AlbumPickerScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-album-pick");
    checkButtonsFit(context);
    click(
        context,
        point(
            context,
            AlbumPickerScreen.class,
            screen -> {
              AbstractButton first = (AbstractButton) screen.children().get(0);
              return new int[] {
                first.getX() + first.getWidth() / 2, first.getY() + first.getHeight() / 2
              };
            }));
    context.waitForScreen(PhotoScreen.class);
  }

  /** Automatic: the next screenshot goes by itself, and is not offered; off again, it asks. */
  private static void checkAutomatic(ClientGameTestContext context) {
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::photosRow));
    waitForPhotos(context, 1);
    context.clickScreenButton("notebook.album.auto.off");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-album-auto");
    LiveBoardsClientGameTest.closeNotebook(context);
    int before = offer(context);
    screenshot(context);
    check(context, offer(context), before, "nothing to ask");
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::photosRow));
    waitForPhotos(context, 2);
    context.clickScreenButton("notebook.album.auto.on");
    openPhoto(context);
    context.clickScreenButton("notebook.album.delete");
    confirm(context, "notebook-album-delete-again");
    waitForPhotos(context, 1);
    LiveBoardsClientGameTest.closeNotebook(context);
    screenshot(context);
    check(context, offer(context) != before, true, "it asks again");
  }

  private static byte[] alexsPhoto() throws IOException {
    try (InputStream in = LivePhotosChecks.class.getResourceAsStream("/alexs-photo.jpg")) {
      return Objects.requireNonNull(in).readAllBytes();
    }
  }

  private static void alexAdds(TestSingleplayerContext world, int number) {
    try {
      LiveBoardsClientGameTest.asPlayer(
          world,
          LiveBoardsClientGameTest.ALEX,
          new LiveRequest.AddPhoto(ALBUM, number, FIRST.taken() + number),
          alexsPhoto());
    } catch (IOException exception) {
      throw new AssertionError("cannot read Alex's photo", exception);
    }
  }

  /** The player's key, through vanilla's own code. */
  private static void screenshot(ClientGameTestContext context) {
    context.getInput().pressKey(options -> options.keyScreenshot);
    context.waitTicks(SETTLE_TICKS * 4);
  }

  private static int offer(ClientGameTestContext context) {
    return context.computeOnClient(client -> NotebookClient.lastPhotoOffer());
  }

  private static void clickOffer(ClientGameTestContext context, int number) {
    context.runOnClient(
        client -> client.player.connection.sendCommand("handynotebook photo " + number));
  }

  private static String me(Minecraft client) {
    return client.player.getGameProfile().name();
  }

  private static void openPhoto(ClientGameTestContext context) {
    context.waitTicks(SETTLE_TICKS);
    context.waitFor(client -> notebookScreen(client).photosLoaded());
    click(context, guiPoint(context, screen -> screen.photoCentre(0)));
    context.waitForScreen(PhotoScreen.class);
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
  }

  private static void back(ClientGameTestContext context) {
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  private static void confirm(ClientGameTestContext context, String screenshot) {
    context.waitForScreen(ConfirmScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot(screenshot);
    context.clickScreenButton("gui.yes");
    context.waitForScreen(NotebookScreen.class);
  }

  /** Until this many are listed and all in sight are drawn. */
  private static void waitForPhotos(ClientGameTestContext context, int count) {
    context.waitFor(
        client ->
            client.gui.screen() instanceof NotebookScreen screen
                && screen.photosShown().size() == count
                && screen.photosLoaded());
  }

  private static long files(TestWorldSave save) {
    Path folder = save.getSaveDirectory().resolve(PHOTOS);
    if (!Files.isDirectory(folder)) {
      return 0;
    }
    try (Stream<Path> all = Files.walk(folder)) {
      return all.filter(file -> file.toString().endsWith(".jpg")).count();
    } catch (IOException exception) {
      throw new AssertionError("cannot list " + folder, exception);
    }
  }
}
