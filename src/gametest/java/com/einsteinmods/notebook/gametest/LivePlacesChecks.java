package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.SETTLE_TICKS;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.check;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkButtonsFit;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkShown;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.click;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.guiPoint;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.notebookScreen;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.openFromPauseMenu;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.showInSpanish;

import com.einsteinmods.notebook.client.LiveMembersScreen;
import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.PlaceEditScreen;
import com.einsteinmods.notebook.client.PlacePickerScreen;
import com.einsteinmods.notebook.client.ShareScreen;
import com.einsteinmods.notebook.client.TextPromptScreen;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.Place;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ConfirmScreen;

/**
 * Lists of places shared in real time, played in the worlds of {@link LiveBoardsClientGameTest}: as
 * the owner (made, filled, taken back) and as a guest of Alex's (who changes it meanwhile).
 */
final class LivePlacesChecks {
  /** The list of Alex's the guest's save holds. */
  static final String LIST = "alexs-list";

  private static final Place GOLD =
      new Place("gold", "Gold farm", 120, 64, -80, Place.OVERWORLD, "minecraft:gold_ingot", null);
  private static final Place FORT =
      new Place("fort", "Fortress", -300, 70, 210, Place.OVERWORLD, "minecraft:blaze_rod", null);

  private LivePlacesChecks() {}

  static LiveContent alexsList() {
    return LiveContent.ofPlaces("Farms", "minecraft:wheat", List.of(GOLD));
  }

  /** Makes a list, adds a place to it and takes it back: the place ends in the player's own. */
  static void owner(ClientGameTestContext context) {
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::placesRow));
    addPlace(context, "Home");
    click(context, guiPoint(context, NotebookScreen::newPlacesRow));
    context.waitForScreen(TextPromptScreen.class);
    context.getInput().typeChars("Bases");
    context.clickScreenButton("gui.done");
    context.waitForScreen(ShareScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-places-list-share");
    showInSpanish(context, "notebook-places-list-share-spanish");
    checkButtonsFit(context);
    context.clickScreenButton("notebook.share");
    context.waitForScreen(NotebookScreen.class);
    context.waitFor(client -> notebookScreen(client).livePlaces().equals(List.of("Bases")));
    context.waitTicks(SETTLE_TICKS);
    checkShown(context, NotebookScreen::placesShown, List.of(), "the new list is shown, empty");
    checkShown(
        context, screen -> screen.liveBoards().contains("Bases"), false, "a list is not a board");
    context.takeScreenshot("notebook-places-list-empty");
    checkButtonsFit(context);

    addPlace(context, "Portal");
    waitForPlaces(context, "Portal");
    checkShown(context, LivePlacesChecks::own, List.of("Home"), "the player's own did not change");
    click(context, guiPoint(context, NotebookScreen::sharePlacesButton));
    context.waitForScreen(LiveMembersScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-places-list-members");
    checkButtonsFit(context);
    context.clickScreenButton("notebook.live.stop");
    confirm(context);
    context.waitFor(client -> notebookScreen(client).livePlaces().isEmpty());
    context.waitTicks(SETTLE_TICKS);
    waitForPlaces(context, "Home", "Portal");
    checkShown(context, LivePlacesChecks::own, List.of("Home", "Portal"), "it came back");
    close(context);
  }

  /** The notebook file is the one {@link #owner} left: it has Home and Portal. */
  static void guest(ClientGameTestContext context, TestSingleplayerContext world) {
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::placesRow));
    addPlace(context, "Secret base");
    click(context, guiPoint(context, screen -> screen.livePlacesRow(0)));
    waitForPlaces(context, "Gold farm");

    // Both add at their own time; each sees the other's at once.
    alex(world, 1, new BoardChange.AddPlaces(List.of(FORT)));
    waitForPlaces(context, "Gold farm", "Fortress");
    addPlace(context, "Village");
    waitForPlaces(context, "Gold farm", "Fortress", "Village");
    click(context, guiPoint(context, NotebookScreen::copyPlaceButton));
    context.waitForScreen(PlacePickerScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-places-list-copy");
    checkButtonsFit(context);
    click(
        context,
        context.computeOnClient(client -> ((PlacePickerScreen) client.gui.screen()).rowCentre(2)));
    context.waitForScreen(NotebookScreen.class);
    waitForPlaces(context, "Gold farm", "Fortress", "Village", "Secret base");
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-places-list");
    showInSpanish(context, "notebook-places-list-spanish");
    checkButtonsFit(context);

    // Alex renames a place while its editor is open here, and deletes another: both are seen, and
    // saving here is the last word.
    click(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
    context.waitForScreen(PlaceEditScreen.class);
    alex(world, 2, new BoardChange.DeletePlace(FORT.id()));
    context.getInput().typeChars("!");
    context.clickScreenButton("notebook.save");
    context.waitForScreen(NotebookScreen.class);
    waitForPlaces(context, "Gold farm!", "Village", "Secret base");

    // One deleted while its editor is open here cannot be saved: it stays deleted.
    click(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
    context.waitForScreen(PlaceEditScreen.class);
    alex(world, 3, new BoardChange.DeletePlace(GOLD.id()));
    context.waitTicks(SETTLE_TICKS * 2);
    context.clickScreenButton("notebook.save");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS * 2);
    waitForPlaces(context, "Village", "Secret base");
    context.takeScreenshot("notebook-places-list-gone");

    click(context, guiPoint(context, NotebookScreen::ownPlacesRow));
    waitForPlaces(context, "Home", "Portal", "Secret base");
    click(context, guiPoint(context, screen -> screen.livePlacesRow(0)));
    waitForPlaces(context, "Village", "Secret base");
    context.clickScreenButton("notebook.live.leave");
    confirm(context);
    context.waitFor(client -> notebookScreen(client).livePlaces().isEmpty());
    waitForPlaces(context, "Home", "Portal", "Secret base");
    close(context);
  }

  private static void alex(TestSingleplayerContext world, int number, BoardChange change) {
    LiveBoardsClientGameTest.asPlayer(
        world, LiveBoardsClientGameTest.ALEX, new LiveRequest.Change(LIST, number, change));
  }

  /** The names of the player's own places. */
  private static List<String> own(NotebookScreen screen) {
    return screen.shownNotebook().places().stream().map(Place::name).toList();
  }

  private static void addPlace(ClientGameTestContext context, String name) {
    click(context, guiPoint(context, NotebookScreen::addPlaceButton));
    context.waitForScreen(PlaceEditScreen.class);
    context.getInput().typeChars(name);
    context.clickScreenButton("notebook.place.my_position");
    context.clickScreenButton("notebook.save");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  private static void confirm(ClientGameTestContext context) {
    context.waitForScreen(ConfirmScreen.class);
    context.clickScreenButton("gui.yes");
    context.waitForScreen(NotebookScreen.class);
  }

  private static void waitForPlaces(ClientGameTestContext context, String... names) {
    List<String> expected = List.of(names);
    Function<NotebookScreen, List<String>> shown = NotebookScreen::placesShown;
    try {
      context.waitFor(
          client ->
              client.gui.screen() instanceof NotebookScreen screen
                  && shown.apply(screen).equals(expected));
    } catch (AssertionError late) {
      check(
          context,
          context.computeOnClient(client -> shown.apply(notebookScreen(client))),
          expected,
          "places shown");
      throw late;
    }
  }

  private static void close(ClientGameTestContext context) {
    LiveBoardsClientGameTest.closeNotebook(context);
  }
}
