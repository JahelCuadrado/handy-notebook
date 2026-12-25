package com.einsteinmods.notebook.gametest;

import com.einsteinmods.notebook.client.CardEditScreen;
import com.einsteinmods.notebook.client.ItemPickerScreen;
import com.einsteinmods.notebook.client.NoteEditScreen;
import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.PaperCheckbox;
import com.einsteinmods.notebook.client.PhotoScreen;
import com.einsteinmods.notebook.client.PlaceEditScreen;
import com.einsteinmods.notebook.client.PlacePickerScreen;
import com.einsteinmods.notebook.client.SettingsScreen;
import com.einsteinmods.notebook.client.ShareScreen;
import com.einsteinmods.notebook.client.TextPromptScreen;
import com.einsteinmods.notebook.client.WorkBookScreen;
import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.Look;
import com.einsteinmods.notebook.core.NoteBoard;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.PlacesLayout;
import com.einsteinmods.notebook.core.Settings;
import com.einsteinmods.notebook.core.SettingsFile;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.core.StickyNote;
import com.einsteinmods.notebook.core.StoragePaths;
import com.einsteinmods.notebook.core.Subtask;
import com.einsteinmods.notebook.core.WorkBook;
import com.einsteinmods.notebook.network.ReceivedNotesPayload;
import com.einsteinmods.notebook.network.ShareNotesPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import org.jspecify.annotations.Nullable;

/**
 * The notebook end to end, with real mouse and keyboard input: the book and quill in the pause menu
 * opens it; a board, two columns and two cards are created; a card is dragged to the other column,
 * and a plain click opens its editor, where it gets a colour, an icon found by searching "diam" and
 * five subtasks with two ticked (the card shows "2/5"); a sticky note is created on the corkboard
 * and dragged; a second board is listed and selected; a place is saved with "My position" at X 800,
 * Y 64, Z -240 (its row shows "Nether: 100, 64, -30"), the player moves 120 blocks north (the row
 * shows "120 blocks · South") and a card is linked to it. The notebook's own dialogs do not save,
 * leaving it does. Leaving the world and opening it again shows the same notebook (card details,
 * the note's new place, the place and the link included); deleting the place leaves the card,
 * without the place; a new world's notebook is empty; a file from a later version is shown
 * read-only and never written over.
 *
 * <p>Also measures, in development only, one frame of a notebook at the 500-card limit (cards with
 * colours, icons and subtasks, and the same cards linked to places), of a corkboard at the 500-note
 * limit and of 200 places (time and bytes allocated on the render thread, vanilla's render states
 * included; with places, also a frame right after the player moved), the rebuild of their layout,
 * and the icon search per keystroke. Not part of {@code build}: run {@code ./gradlew
 * runClientGameTest} (muted, small window).
 */
public final class NotebookClientGameTest implements FabricClientGameTest {
  private static final List<String> WORDLESS = List.of("ColorSwatch", "PersonButton");
  private static final String REPORT_PREFIX = "[notebook-measure] ";
  private static final String PAUSE_BUTTON_KEY = "notebook.button";
  private static final String ADD_COLUMN_KEY = "notebook.column.add";
  private static final String ICON_KEY = "notebook.card.icon";
  private static final String ADD_SUBTASK_KEY = "notebook.subtask.add";
  private static final String SAVE_KEY = "notebook.save";
  private static final int SUBTASKS = 5;
  private static final int[] TICKED_SUBTASKS = {1, 3};
  private static final String[] SEARCHES = {"d", "di", "dia", "diam", "diamond", "stone", ""};
  private static final int WARM_SEARCHES = 200;
  private static final double PICKER_SCROLL = -3.0;
  private static final String ADD_NOTE_KEY = "notebook.note.add";
  private static final int NOTE_DRAG_X = 70;
  private static final int NOTE_DRAG_Y = 30;
  private static final int NOTE_GRID_COLUMNS = 25;
  private static final int NOTE_STRIDE_X = 100;
  private static final int NOTE_STRIDE_Y = 76;
  private static final int PILE_STEP = 7;
  private static final int PILE_SIZE = 60;
  private static final int NEW_NOTE_OFFSET = 8;
  private static final int NEW_NOTE_STEP = 12;
  private static final int NEW_NOTE_PLACES = 8;
  private static final Dye[] DYES = Dye.values();
  private static final String[] FULL_ICONS = {
    "minecraft:diamond", "minecraft:oak_log", "minecraft:iron_ingot", "minecraft:torch"
  };
  private static final int MEASURED_SEARCHES = 700;
  static final int SETTLE_TICKS = 3;
  static final Runnable NO_MOVE = () -> {};
  private static final int WARM_FRAMES = 200;
  private static final int MEASURED_FRAMES = 1000;
  private static final int MEASURED_REFRESHES = 20;
  private static final double NANOS_PER_MICRO = 1_000.0;
  static final int WIDE_COLUMNS = 5;
  private static final double SCROLL_TO_MIDDLE = -400.0;
  private static final int BIG_GUI_WIDTH = 960;
  private static final int BIG_GUI_HEIGHT = 540;
  private static final List<String> DEFAULT_COLUMNS = List.of("To do", "Doing", "Done");
  private static final List<String> COLUMNS_AFTER_ADD = List.of("To do", "Doing", "Done", "Ideas");
  private static final String LONG_DIMENSION =
      "somemod:a_dimension_with_quite_a_long_name_for_a_button";
  private static final String ADD_PLACE_KEY = "notebook.place.add";
  private static final String MY_POSITION_KEY = "notebook.place.my_position";
  private static final String NO_PLACE_KEY = "notebook.card.place.none";
  private static final String DELETE_PLACE_KEY = "notebook.place.delete";
  private static final String YES_KEY = "gui.yes";
  private static final String PLACE_NAME = "Base portal";
  private static final int PLACE_X = 800;
  private static final int PLACE_Y = 64;
  private static final int PLACE_Z = -240;
  private static final int NORTH_STEP = 120;
  private static final int MEASURED_PLACES = 200;
  private static final int MIN_SUBTASKS = 5;
  private static final int SUBTASK_SPREAD = 6;
  private static final String FORTRESS_ID = "fortress";
  private static final String FORTRESS_NAME = "Fortress";
  private static final int PLACE_SPREAD = 37;
  private static final String GRID_ICON = "minecraft:red_bed";
  private static final String HUB_ID = "hub";
  private static final String TRIPS_ICON = "minecraft:spyglass";

  /** Vanilla never makes a GUI smaller than 320x240; 427x240 is a 1280x720 window's. */
  private static final int[][] SMALL_GUIS = {{320, 240}, {427, 240}};

  /** {@code AbstractButton}: what a text keeps free on each side before it slides. */
  private static final int VANILLA_TEXT_MARGIN = 2;

  private static final UUID ALEX = new UUID(0, 1);
  private static final int VANILLA_PACKET_BYTES = 32767;

  @Override
  public void runTest(ClientGameTestContext context) {
    if (DemoGifsClientGameTest.recording()) {
      return;
    }
    checkDyesAreVanillas(context);
    TestWorldSave save;
    StickyNote movedNote;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      save = world.getWorldSave();
      checkWorkBook(context, world);
      openFromPauseMenu(context);
      checkShown(
          context, NotebookScreen::shownNotebook, Notebook.EMPTY, "a new world starts empty");

      newBoard(context, "Base");
      check(
          context,
          boardShown(context, 0).columns().stream().map(Column::title).toList(),
          DEFAULT_COLUMNS,
          "a new board starts with To do, Doing and Done");
      addCard(context, 0, "Iron farm");
      addCard(context, 0, "Portal");
      context.takeScreenshot("notebook-board");
      Path file = ownFile(context, save);
      if (Files.exists(file)) {
        throw new AssertionError("the notebook's own dialogs must not save: " + file);
      }

      // Drag "Iron farm" to the empty "Doing" column, level with where it was.
      int[] from = guiPoint(context, screen -> screen.cardCentre(0, 0));
      int[] to = {guiPoint(context, screen -> screen.addCardButton(1))[0], from[1]};
      drag(context, from, to, "notebook-dragging-a-card");
      Board moved = boardShown(context, 0);
      check(context, cardTitles(moved, 0), List.of("Portal"), "the card left its column");
      check(context, cardTitles(moved, 1), List.of("Iron farm"), "the card reached the other one");

      // A plain click edits the card: a colour, an icon found by searching, five subtasks.
      click(context, guiPoint(context, screen -> screen.cardCentre(1, 0)));
      context.waitForScreen(CardEditScreen.class);
      click(context, point(context, CardEditScreen.class, editor -> editor.swatchCentre(Dye.RED)));
      String icon = pickIcon(context, "diam");
      for (int subtask = 0; subtask < SUBTASKS; subtask++) {
        context.clickScreenButton(ADD_SUBTASK_KEY);
        context.waitTicks(SETTLE_TICKS);
        context.getInput().typeChars("Step " + (subtask + 1));
      }
      for (int subtask : TICKED_SUBTASKS) {
        click(context, point(context, CardEditScreen.class, editor -> editor.subtaskTick(subtask)));
      }
      // The start of a subtask's text is the text's, not its tick's (checked with the saved card).
      click(context, point(context, CardEditScreen.class, editor -> editor.subtaskTextStart(0)));
      // Moving a subtask keeps the description focused, with its cursor where it was.
      click(context, point(context, CardEditScreen.class, CardEditScreen::descriptionCentre));
      context.getInput().typeChars("Near");
      click(context, point(context, CardEditScreen.class, editor -> editor.moveUpButton(2)));
      context.getInput().typeChars(" spawn");
      context.takeScreenshot("notebook-card-editor");
      showInSpanish(context, "notebook-card-editor-spanish");
      checkButtonsFit(context);
      context.clickScreenButton(SAVE_KEY);
      context.waitForScreen(NotebookScreen.class);
      context.waitTicks(SETTLE_TICKS);
      Card detailed = boardShown(context, 0).columns().get(1).cards().getFirst();
      check(context, detailed.color(), Dye.RED, "the card keeps the colour picked");
      check(context, detailed.icon(), icon, "the card keeps the icon picked");
      check(
          context,
          detailed.subtasks().stream().map(Subtask::text).toList(),
          List.of("Step 1", "Step 3", "Step 2", "Step 4", "Step 5"),
          "the card keeps the subtasks typed, the third moved up");
      check(
          context, detailed.text(), "Near spawn", "typing after a move goes on in the description");
      checkShown(context, screen -> screen.cardProgress(1, 0), "2/5", "the card shows 2/5");
      checkShown(
          context,
          screen -> screen.cardSubtasks(1, 0),
          List.of("Step 1", "Step 3", "Step 2", "Step 4", "Step 5"),
          "the card shows each of its five subtasks");
      context.takeScreenshot("notebook-board-details");
      checkTicks(context);
      checkButtonsFit(context);
      showInSpanish(context, "notebook-board-spanish");
      checkSettings(context);

      // The corkboard: a new sticky note, dragged to another place.
      click(context, guiPoint(context, NotebookScreen::notesRow));
      context.clickScreenButton(ADD_NOTE_KEY);
      context.waitForScreen(NoteEditScreen.class);
      context.getInput().typeChars("Buy bones");
      context.clickScreenButton(SAVE_KEY);
      context.waitForScreen(NotebookScreen.class);
      context.waitTicks(SETTLE_TICKS);
      StickyNote added = notesShown(context).getFirst();
      checkTextLimit(context);
      int[] noteFrom = guiPoint(context, screen -> screen.noteCentre(0));
      drag(
          context,
          noteFrom,
          new int[] {noteFrom[0] + NOTE_DRAG_X, noteFrom[1] + NOTE_DRAG_Y},
          "notebook-dragging-a-note");
      movedNote =
          new StickyNote(
              "Buy bones",
              StickyNote.DEFAULT_COLOR,
              added.x() + NOTE_DRAG_X,
              added.y() + NOTE_DRAG_Y);
      check(
          context, notesShown(context), List.of(movedNote), "the note moved where it was dropped");
      context.takeScreenshot("notebook-corkboard");
      checkNoteBoards(context);
      click(context, guiPoint(context, NotebookScreen::boardsRow));

      // A second board is listed in the sidebar; clicking the first one shows it again.
      newBoard(context, "Farms");
      checkShown(context, NotebookScreen::shownBoard, 1, "a new board is shown");
      click(context, guiPoint(context, screen -> screen.boardRow(0)));
      checkShown(
          context, NotebookScreen::shownBoard, 0, "clicking a board in the sidebar shows it");
      pickOpenIcon(context, "diamond_pickaxe");
      checkShown(
          context,
          screen -> screen.shownNotebook().boards().getFirst().icon(),
          "minecraft:diamond_pickaxe",
          "a click on the open board's icon changes it");
      context.takeScreenshot("notebook-two-boards");

      // A place saved where the player stands, its Nether equivalent, then its distance.
      closeAndRun(context, world, "gamemode spectator @a");
      teleport(context, world, PLACE_Z);
      openFromPauseMenu(context);
      click(context, guiPoint(context, NotebookScreen::placesRow));
      context.clickScreenButton(ADD_PLACE_KEY);
      context.waitForScreen(PlaceEditScreen.class);
      context.getInput().typeChars(PLACE_NAME);
      context.clickScreenButton(MY_POSITION_KEY);
      context.waitTicks(SETTLE_TICKS);
      check(
          context,
          context.computeOnClient(
              client -> ((PlaceEditScreen) client.gui.screen()).typedCoordinates()),
          List.of("800", "64", "-240"),
          "My position fills the player's block position");
      context.takeScreenshot("notebook-place-editor");
      checkButtonsFit(context);
      context.clickScreenButton(SAVE_KEY);
      context.waitForScreen(NotebookScreen.class);
      context.waitTicks(SETTLE_TICKS);
      Place saved = placesShown(context).getFirst();
      check(
          context,
          List.of(saved.name(), saved.x(), saved.y(), saved.z(), saved.dimension()),
          List.of(PLACE_NAME, PLACE_X, PLACE_Y, PLACE_Z, Place.OVERWORLD),
          "the place keeps the player's position and dimension");
      checkShown(
          context,
          screen -> screen.placeRowTexts(0),
          List.of(PLACE_NAME, "You are here", "800, 64, -240 · Overworld", "Nether: 100, 64, -30"),
          "the row shows the place and its Nether equivalent");
      closeAndRun(context, world, "gamemode spectator @a");
      teleport(context, world, PLACE_Z - NORTH_STEP);
      openFromPauseMenu(context);
      click(context, guiPoint(context, NotebookScreen::placesRow));
      checkShown(
          context,
          screen -> screen.placeRowTexts(0).get(1),
          "120 blocks · South",
          "120 blocks north of the place, it lies south");
      context.takeScreenshot("notebook-places");

      // A card linked to the place shows it and its distance.
      click(context, guiPoint(context, NotebookScreen::boardsRow));
      click(context, guiPoint(context, screen -> screen.cardCentre(1, 0)));
      context.waitForScreen(CardEditScreen.class);
      context.clickScreenButton(NO_PLACE_KEY);
      context.waitForScreen(PlacePickerScreen.class);
      context.waitTicks(SETTLE_TICKS);
      checkButtonsFit(context);
      click(context, point(context, PlacePickerScreen.class, picker -> picker.rowCentre(0)));
      context.waitForScreen(CardEditScreen.class);
      context.clickScreenButton(SAVE_KEY);
      context.waitForScreen(NotebookScreen.class);
      context.waitTicks(SETTLE_TICKS);
      check(
          context,
          boardShown(context, 0).columns().get(1).cards().getFirst().place(),
          saved.id(),
          "the card links to the place");
      List<String> cardPlace =
          context.computeOnClient(client -> notebookScreen(client).cardPlaceTexts(1, 0));
      check(
          context,
          cardPlace.size() == 2
              && cardPlace.get(0).startsWith(PLACE_NAME)
              && cardPlace.get(1).startsWith("120 blocks"),
          true,
          "the card shows the place and its distance: " + cardPlace);
      context.takeScreenshot("notebook-card-with-place");

      // A place in the Nether, seen from the Overworld: no distance, its dimension instead.
      context.runOnClient(
          client -> {
            NotebookScreen screen = notebookScreen(client);
            Notebook withFortress =
                screen
                    .shownNotebook()
                    .withPlaceAdded(
                        new Place(
                            FORTRESS_ID, FORTRESS_NAME, 100, 70, -30, Place.NETHER, "", null));
            Board base = withFortress.boards().getFirst();
            Card portal = base.columns().getFirst().cards().getFirst();
            screen.replaceNotebook(
                withFortress.withBoardReplaced(
                    0,
                    base.withCardReplaced(
                        0,
                        0,
                        new Card(
                            portal.title(),
                            portal.text(),
                            portal.done(),
                            portal.color(),
                            portal.icon(),
                            portal.subtasks(),
                            FORTRESS_ID))));
          });
      context.waitTicks(SETTLE_TICKS);
      checkShown(
          context,
          screen -> screen.cardPlaceTexts(0, 0).get(1),
          "The Nether",
          "a card linked to a Nether place shows the dimension, not a distance");
      click(context, guiPoint(context, NotebookScreen::placesRow));
      checkShown(
          context,
          NotebookScreen::placesShown,
          List.of(PLACE_NAME),
          "only this dimension's places show at first");
      checkButtonsFit(context);
      context.takeScreenshot("notebook-places-this-dimension");
      click(context, guiPoint(context, NotebookScreen::placesFilterButton));
      checkShown(
          context,
          NotebookScreen::placesShown,
          List.of(PLACE_NAME, FORTRESS_NAME),
          "the button shows those of every dimension");
      check(context, savedSettings(context).placesHereOnly(), false, "the filter is remembered");
      checkShown(
          context,
          screen -> screen.placeRowTexts(1).subList(1, 2),
          List.of(""),
          "a Nether place seen from the Overworld shows no distance");
      context.takeScreenshot("notebook-places-two-dimensions");
      checkPlacesGrid(context);

      // Last on this board: "+ Add column" scrolls the board to its new end.
      click(context, guiPoint(context, NotebookScreen::boardsRow));
      addColumn(context, "Ideas");
      checkPhotos(context);

      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      if (!Files.isRegularFile(file)) {
        throw new AssertionError("closing the notebook must save " + file);
      }
      context.setScreen(() -> null);
    }

    try (TestSingleplayerContext world = save.open()) {
      world.getConnection().waitForChunksRender();
      openFromPauseMenu(context);
      Notebook reopened = context.computeOnClient(client -> notebookScreen(client).shownNotebook());
      check(
          context,
          reopened.boards().stream().map(Board::title).toList(),
          List.of("Base", "Farms"),
          "the boards are still there after leaving the world");
      Board base = reopened.boards().getFirst();
      check(
          context,
          base.columns().stream().map(Column::title).toList(),
          COLUMNS_AFTER_ADD,
          "the columns are still there");
      check(context, cardTitles(base, 1), List.of("Iron farm"), "the moved card stayed moved");
      Card kept = base.columns().get(1).cards().getFirst();
      check(context, kept.color(), Dye.RED, "the colour is still there");
      check(context, kept.subtasksDone(), TICKED_SUBTASKS.length, "the ticks are still there");
      check(
          context,
          reopened.noteBoards(),
          List.of(
              NoteBoard.FIRST.withNoteAdded(movedNote),
              new NoteBoard("Trips", TRIPS_ICON, List.of())),
          "the note is where it was dropped, and the other corkboard is there");
      check(
          context,
          reopened.places().stream().map(Place::name).toList(),
          List.of(PLACE_NAME, FORTRESS_NAME),
          "the places are still there");
      check(
          context,
          kept.place(),
          reopened.places().getFirst().id(),
          "the card still links to the place");

      // The grid is remembered for the player, not the world; back to the list.
      click(context, guiPoint(context, NotebookScreen::placesRow));
      checkShown(
          context,
          NotebookScreen::placesLayout,
          PlacesLayout.GRID,
          "the grid is still shown after leaving the world");
      click(context, guiPoint(context, NotebookScreen::placesLayoutButton));
      checkShown(
          context,
          NotebookScreen::placesLayout,
          PlacesLayout.LIST,
          "the button goes back to the list");
      check(context, savedLayout(context), PlacesLayout.LIST, "the list choice is saved");

      // Deleting the place leaves the card, without the place.
      click(context, guiPoint(context, NotebookScreen::placesRow));
      click(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
      context.waitForScreen(PlaceEditScreen.class);
      context.clickScreenButton(DELETE_PLACE_KEY);
      context.waitTicks(SETTLE_TICKS);
      context.clickScreenButton(YES_KEY);
      context.waitForScreen(NotebookScreen.class);
      context.waitTicks(SETTLE_TICKS);
      check(
          context,
          placesShown(context).stream().map(Place::name).toList(),
          List.of(FORTRESS_NAME),
          "the place is deleted");
      // Back to this dimension's only: the one place left is in the Nether.
      click(context, guiPoint(context, NotebookScreen::placesFilterButton));
      checkShown(context, NotebookScreen::placesShown, List.of(), "the Nether place is left out");
      check(context, savedSettings(context).placesHereOnly(), true, "and it is remembered");
      context.takeScreenshot("notebook-places-none-here");
      click(context, guiPoint(context, NotebookScreen::boardsRow));
      check(
          context,
          cardTitles(boardShown(context, 0), 1),
          List.of("Iron farm"),
          "the linked card is still there");
      checkShown(
          context,
          screen -> screen.cardPlaceTexts(1, 0),
          List.of(),
          "the card no longer shows a place");
      context.takeScreenshot("notebook-card-place-deleted");
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      context.setScreen(() -> null);
    }

    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      openFromPauseMenu(context);
      checkShown(
          context, NotebookScreen::shownNotebook, Notebook.EMPTY, "another world's is empty");
      measure(context, "5 columns x 100 cards", fullNotebook(WIDE_COLUMNS), false);
      context.takeScreenshot("notebook-500-cards");
      measure(context, "1 column x 500 cards, scrolled", fullNotebook(1), true);
      // The biggest common GUI: a 1920x1080 screen at GUI scale 2 shows the most cards at once.
      context.getInput().resizeWindow(BIG_GUI_WIDTH, BIG_GUI_HEIGHT);
      context.runOnClient(
          client -> {
            client.options.guiScale().set(1);
            client.resizeGui();
          });
      context.waitTicks(SETTLE_TICKS);
      measure(context, "5 columns x 100 cards", fullNotebook(WIDE_COLUMNS), false);
      context.takeScreenshot("notebook-500-cards-big-gui");
      measure(context, "5 columns x 100 cards linked to places", linkedNotebook(), false);
      measureMoving(context, "5 columns x 100 cards linked to places");
      context.takeScreenshot("notebook-500-linked-cards-big-gui");
      click(context, guiPoint(context, NotebookScreen::placesRow));
      measure(context, MEASURED_PLACES + " places", linkedNotebook(), false);
      measureMoving(context, MEASURED_PLACES + " places");
      context.takeScreenshot("notebook-200-places-big-gui");
      click(context, guiPoint(context, NotebookScreen::placesLayoutButton));
      measure(context, MEASURED_PLACES + " places in a grid", linkedNotebook(), false);
      measureMoving(context, MEASURED_PLACES + " places in a grid");
      context.takeScreenshot("notebook-200-places-grid-big-gui");
      click(context, guiPoint(context, NotebookScreen::placesLayoutButton));
      click(context, guiPoint(context, NotebookScreen::notesRow));
      measure(context, "500 notes spread over the corkboard", spreadNotes(), false);
      context.takeScreenshot("notebook-500-notes-big-gui");
      measure(context, "500 notes piled in view", piledNotes(), false);
      context.takeScreenshot("notebook-500-notes-piled");
      measure(context, "500 notes stacked as added", stackedNotes(), false);
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      context.setScreen(() -> null);
    }

    // A file from a later version is shown read-only and never written over.
    TestWorldSave newerSave;
    Path file;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      newerSave = world.getWorldSave();
      file = ownFile(context, newerSave);
    }
    String newer =
        "{\"version\": 2, \"boards\": [{\"title\": \"Future\"}],"
            + " \"places\": [{\"id\": \"old\", \"name\": \"Old place\", \"x\": 1, \"y\": 2,"
            + " \"z\": 3}], \"notes\": [{\"text\": \"Old\", \"x\": 0, \"y\": 0}]}";
    // Written with the world closed: the notebook is read on joining.
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(file, newer);
    } catch (IOException exception) {
      throw new AssertionError("cannot write " + file, exception);
    }
    try (TestSingleplayerContext world = newerSave.open()) {
      world.getConnection().waitForChunksRender();
      openFromPauseMenu(context);
      Notebook future =
          Notebook.EMPTY
              .withBoardAdded("Future")
              .withNoteAdded(0, new StickyNote("Old", StickyNote.DEFAULT_COLOR, 0, 0))
              .withPlaceAdded(new Place("old", "Old place", 1, 2, 3, Place.OVERWORLD, "", null));
      checkShown(context, NotebookScreen::shownNotebook, future, "a newer file is shown");
      context.runOnClient(
          client -> notebookScreen(client).replaceNotebook(Notebook.EMPTY.withBoardAdded("Edit")));
      checkShown(context, NotebookScreen::shownNotebook, future, "a newer file takes no edits");
      context.takeScreenshot("notebook-read-only");
      // A read-only note still opens, to be read; typing changes nothing.
      click(context, guiPoint(context, NotebookScreen::notesRow));
      click(context, guiPoint(context, screen -> screen.noteCentre(0)));
      context.waitForScreen(NoteEditScreen.class);
      context.getInput().typeChars("x");
      context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
      context.takeScreenshot("notebook-read-only-note");
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(NotebookScreen.class);
      checkShown(context, NotebookScreen::shownNotebook, future, "reading a note changes nothing");
      // A read-only place opens too; typing and "My position" change nothing.
      click(context, guiPoint(context, NotebookScreen::placesRow));
      click(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
      context.waitForScreen(PlaceEditScreen.class);
      context.getInput().typeChars("x");
      context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
      // The GameTest presses even an inactive button: the screen itself must refuse.
      context.clickScreenButton(MY_POSITION_KEY);
      check(
          context,
          context.computeOnClient(
              client -> ((PlaceEditScreen) client.gui.screen()).typedCoordinates()),
          List.of("1", "2", "3"),
          "a read-only place takes no typing and no position");
      context.takeScreenshot("notebook-read-only-place");
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(NotebookScreen.class);
      checkShown(context, NotebookScreen::shownNotebook, future, "reading a place changes nothing");
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      try {
        check(context, Files.readString(file), newer, "a newer file is never written over");
      } catch (IOException exception) {
        throw new AssertionError("cannot read " + file, exception);
      }
      context.setScreen(() -> null);
    }

    checkSharing(context);
  }

  /** The real network path: the payload types, their codecs, Fabric's splitting and the relay. */
  private static void checkBigShareReachesTheServer(ClientGameTestContext context) {
    List<Card> cards =
        Collections.nCopies(20, new Card("Big", "y".repeat(NotebookLimits.MAX_TEXT_LENGTH), false));
    SharedContent big = SharedContent.column(new Column("Big", cards), List.of());
    byte[] bytes = big.encode();
    check(context, bytes.length > VANILLA_PACKET_BYTES, true, "over vanilla's packet limit");
    List<String> replies = new CopyOnWriteArrayList<>();
    ClientReceiveMessageEvents.GAME.register(
        (message, overlay) -> {
          if (message.getContents() instanceof TranslatableContents contents) {
            replies.add(contents.getKey());
          }
        });
    context.runOnClient(
        client ->
            ClientPlayNetworking.send(
                new ShareNotesPayload(true, List.of(), big.kind().ordinal(), bytes)));
    context.waitTicks(SETTLE_TICKS * 2);
    check(
        context,
        replies.contains("notebook.share.dropped.nobody"),
        true,
        "the server read the big share and answered, was " + replies);
  }

  /**
   * Sharing in singleplayer (the integrated server has Notebook): the board's Share button opens
   * the share screen (no other players: Send stays off); a share over vanilla's 32 KB packet limit
   * reaches the server, which answers in the chat that nobody got it; then a card received from
   * "Alex", linked to a place, accepted with the chat line's command: it lands in a new "Received"
   * column of the open board, its place under a new id; accepting again or an unknown number adds
   * nothing.
   */
  private static void checkSharing(ClientGameTestContext context) {
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      openFromPauseMenu(context);
      newBoard(context, "Base");
      addCard(context, 0, "Iron farm");
      click(context, guiPoint(context, NotebookScreen::shareBoardButton));
      context.waitForScreen(ShareScreen.class);
      check(
          context,
          context.computeOnClient(client -> ((ShareScreen) client.gui.screen()).canSendNow()),
          false,
          "Send waits for someone to be chosen");
      click(context, point(context, ShareScreen.class, ShareScreen::everyoneCentre));
      check(
          context,
          context.computeOnClient(client -> ((ShareScreen) client.gui.screen()).canSendNow()),
          false,
          "nor to Everyone while nobody else is online");
      context.takeScreenshot("notebook-share-screen");
      checkButtonsFit(context);
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(NotebookScreen.class);
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      context.setScreen(() -> null);

      checkBigShareReachesTheServer(context);

      Place hub = new Place(HUB_ID, "Nether hub", 10, 70, -10, Place.NETHER, "", Dye.PURPLE);
      Card shared =
          new Card("Gold farm", "Build above the hub", false, Dye.YELLOW, "", List.of(), HUB_ID);
      SharedContent content = SharedContent.card(shared, List.of(hub));
      context.runOnClient(
          client ->
              NotebookClient.receiveShare(
                  client,
                  new ReceivedNotesPayload(
                      ALEX, "Alex", content.kind().ordinal(), content.encode())));
      context.waitTicks(SETTLE_TICKS);
      // The chat line's button runs this command; Fabric runs it on the client.
      context.runOnClient(client -> client.player.connection.sendCommand("handynotebook accept 1"));
      context.waitTicks(SETTLE_TICKS);
      openFromPauseMenu(context);
      Notebook accepted = context.computeOnClient(client -> notebookScreen(client).shownNotebook());
      Board base = accepted.boards().getFirst();
      check(
          context,
          base.columns().stream().map(Column::title).toList(),
          List.of("To do", "Doing", "Done", "Received"),
          "a Received column is added to the open board");
      Card received = base.columns().getLast().cards().getFirst();
      check(context, received.title(), "Gold farm", "the card lands in Received");
      Place receivedPlace = accepted.place(received.place());
      check(
          context,
          receivedPlace != null && !HUB_ID.equals(received.place()),
          true,
          "its place comes along under a new id");
      check(context, receivedPlace.name(), "Nether hub", "the card links to the received place");
      context.takeScreenshot("notebook-share-received");
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      context.setScreen(() -> null);

      context.runOnClient(client -> client.player.connection.sendCommand("handynotebook accept 1"));
      context.runOnClient(
          client -> client.player.connection.sendCommand("handynotebook accept 99"));
      context.waitTicks(SETTLE_TICKS);
      openFromPauseMenu(context);
      checkShown(
          context,
          NotebookScreen::shownNotebook,
          accepted,
          "accepting twice or an unknown share adds nothing");
      context.getInput().pressKey(InputConstants.KEY_ESCAPE);
      context.waitForScreen(PauseScreen.class);
      context.setScreen(() -> null);
    }
  }

  /**
   * With the notebook open in Coordinates ("Base portal" 120 blocks away, "Fortress" in the Nether)
   * and the list shown: the place editor's icon button without an icon, then the grid (tiles,
   * tooltip, a click opens the place) and the choice kept after reopening the notebook and in the
   * settings file. Gives "Base portal" an icon and a colour; leaves the grid on.
   */
  private static void checkPlacesGrid(ClientGameTestContext context) {
    click(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
    context.waitForScreen(PlaceEditScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-place-editor-empty-icon");
    // Enter in the name box saves: the place is written, still without an icon.
    context.getInput().pressKey(InputConstants.KEY_RETURN);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
    check(context, placesShown(context).getFirst().icon(), "", "the placeholder is never saved");
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          Notebook shown = screen.shownNotebook();
          Place base = shown.places().getFirst();
          screen.replaceNotebook(
              shown.withPlaceReplaced(
                  0,
                  new Place(
                      base.id(),
                      base.name(),
                      base.x(),
                      base.y(),
                      base.z(),
                      base.dimension(),
                      GRID_ICON,
                      Dye.LIME)));
        });
    context.waitTicks(SETTLE_TICKS);
    checkShown(context, NotebookScreen::placesLayout, PlacesLayout.LIST, "the list by default");

    click(context, guiPoint(context, NotebookScreen::placesLayoutButton));
    checkShown(context, NotebookScreen::placesLayout, PlacesLayout.GRID, "the button shows a grid");
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          int[] button = screen.placesLayoutButton();
          screen.mouseScrolled(button[0], button[1], 0.0, 1.0);
          screen.mouseScrolled(button[0], button[1], 0.0, -1.0);
          screen.mouseScrolled(button[0], button[1], 0.0, -1.0);
        });
    checkShown(
        context,
        NotebookScreen::placesLayout,
        PlacesLayout.GRID,
        "the mouse wheel over the button does not switch the view");
    checkShown(
        context,
        screen -> screen.placeTileTexts(0),
        List.of(PLACE_NAME, "120 blocks · South"),
        "a tile shows the name and the distance");
    checkShown(
        context,
        screen -> screen.placeTileTexts(1),
        List.of(FORTRESS_NAME, "The Nether"),
        "a tile in another dimension shows the dimension");
    context.takeScreenshot("notebook-places-grid");
    moveTo(context, guiPoint(context, screen -> screen.placeTileCentre(0)));
    context.waitTicks(SETTLE_TICKS);
    checkShown(
        context,
        NotebookScreen::placeTooltip,
        List.of(
            PLACE_NAME, "800, 64, -240 · Overworld", "Nether: 100, 64, -30", "120 blocks · South"),
        "hovering a tile shows its coordinates, equivalent and distance");
    context.takeScreenshot("notebook-places-grid-tooltip");

    click(context, guiPoint(context, screen -> screen.placeTileCentre(0)));
    context.waitForScreen(PlaceEditScreen.class);
    check(
        context,
        context.computeOnClient(
            client -> ((PlaceEditScreen) client.gui.screen()).typedCoordinates()),
        List.of("800", "64", "-240"),
        "clicking a tile opens its place");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    checkLongDimension(context);
    checkPlainLook(context);

    // The leather beside a row is not the row.
    int[] notes = guiPoint(context, NotebookScreen::notesRow);
    click(context, new int[] {1, notes[1]});
    checkShown(context, NotebookScreen::showsPlaces, true, "the cover opens no section");

    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(PauseScreen.class);
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::placesRow));
    checkShown(
        context, NotebookScreen::placesLayout, PlacesLayout.GRID, "the grid stays after reopening");
    check(context, savedLayout(context), PlacesLayout.GRID, "the grid choice is saved");
  }

  /** A modded dimension with a long id: the button shows what fits of it. */
  private static void checkLongDimension(ClientGameTestContext context) {
    Notebook before = context.computeOnClient(client -> notebookScreen(client).shownNotebook());
    Place base = before.places().getFirst();
    Place far =
        new Place(
            base.id(), base.name(), base.x(), base.y(), base.z(), LONG_DIMENSION, "", base.color());
    context.runOnClient(
        client -> notebookScreen(client).replaceNotebook(before.withPlaceReplaced(0, far)));
    context.waitTicks(SETTLE_TICKS);
    click(context, guiPoint(context, screen -> screen.placeTileCentre(0)));
    context.waitForScreen(PlaceEditScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-place-long-dimension");
    checkButtonsFit(context);
    // It is the last of the choices: Shift goes back to the End, and a plain click returns to it.
    context.getInput().holdShift();
    click(context, point(context, PlaceEditScreen.class, PlaceEditScreen::dimensionCentre));
    context.getInput().releaseShift();
    checkDimension(context, Place.END, "Shift goes back one dimension");
    click(context, point(context, PlaceEditScreen.class, PlaceEditScreen::dimensionCentre));
    checkDimension(context, LONG_DIMENSION, "a click goes on to the next one");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    context.runOnClient(client -> notebookScreen(client).replaceNotebook(before));
    context.waitTicks(SETTLE_TICKS);
  }

  private static void checkDimension(ClientGameTestContext context, String expected, String what) {
    check(
        context,
        context.computeOnClient(
            client -> ((PlaceEditScreen) client.gui.screen()).chosenDimension()),
        expected,
        what);
  }

  /** On "Iron farm" (five subtasks, two ticked): its boxes tick without opening it. */
  private static void checkTicks(ClientGameTestContext context) {
    click(context, guiPoint(context, screen -> screen.subtaskBox(1, 0, 0)));
    checkShown(context, screen -> screen.cardProgress(1, 0), "3/5", "a subtask ticked on the card");
    click(context, guiPoint(context, screen -> screen.cardBox(1, 0)));
    check(
        context,
        boardShown(context, 0).columns().get(1).cards().getFirst().done(),
        true,
        "the card marked done");
    context.takeScreenshot("notebook-ticked-on-the-card");
    click(context, guiPoint(context, screen -> screen.cardBox(1, 0)));
    click(context, guiPoint(context, screen -> screen.subtaskBox(1, 0, 0)));
    Card back = boardShown(context, 0).columns().get(1).cards().getFirst();
    check(context, List.of(back.done(), back.subtasksDone()), List.of(false, 2), "and cleared");
  }

  /** Spanish texts are longer: here the top bar needs its second row. */
  static void showInSpanish(ClientGameTestContext context, String screenshot) {
    Language english = Language.getInstance();
    context.runOnClient(
        client -> {
          Language.inject(
              ClientLanguage.loadFrom(
                  client.getResourceManager(), List.of("en_us", "es_es"), false));
          client.gui.screen().resize(client.gui.screen().width, client.gui.screen().height);
        });
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot(screenshot);
    context.runOnClient(
        client -> {
          Language.inject(english);
          client.gui.screen().resize(client.gui.screen().width, client.gui.screen().height);
        });
    context.waitTicks(SETTLE_TICKS);
  }

  /**
   * From Boards: Screenshots lists the pictures this test has taken, newest first; one opens big,
   * the next is one key away, and none is touched. Leaves the notebook in Boards.
   */
  private static void checkPhotos(ClientGameTestContext context) {
    click(context, guiPoint(context, NotebookScreen::photosRow));
    context.waitFor(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          return screen.photosShown().size() > 2 && screen.photosLoaded();
        });
    context.waitTicks(SETTLE_TICKS);
    checkButtonsFit(context);
    context.waitFor(client -> notebookScreen(client).photosLoaded());
    context.takeScreenshot("notebook-photos");
    // "My screenshots" gets an icon from its row.
    pickOpenIcon(context, "painting");
    check(context, savedSettings(context).photosIcon(), "minecraft:painting", "own icon saved");
    context.waitFor(client -> notebookScreen(client).photosLoaded());
    context.takeScreenshot("notebook-photos-icon");
    showInSpanish(context, "notebook-photos-spanish");
    // Every resize lists the folder again, and the pictures above are in it.
    List<String> names = context.computeOnClient(client -> notebookScreen(client).photosShown());
    click(context, guiPoint(context, screen -> screen.photoCentre(0)));
    context.waitForScreen(PhotoScreen.class);
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
    check(context, photoShown(context), names.get(0), "a click opens that photo");
    context.takeScreenshot("notebook-photo-open");
    checkButtonsFit(context);
    context.getInput().pressKey(InputConstants.KEY_RIGHT);
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
    check(context, photoShown(context), names.get(1), "the right key shows the one before it");
    click(context, photoArrow(context, 0));
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
    check(context, photoShown(context), names.get(0), "the left arrow goes back to the newer one");
    click(context, photoArrow(context, 1));
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
    check(context, photoShown(context), names.get(1), "the right arrow shows the older one");
    context.takeScreenshot("notebook-photo-arrows");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
    click(context, guiPoint(context, NotebookScreen::boardsRow));
  }

  /** The middle of the arrow at the left (0) or at the right (1) of the opened photo. */
  private static int[] photoArrow(ClientGameTestContext context, int side) {
    return point(
        context,
        PhotoScreen.class,
        photo -> {
          AbstractButton arrow = (AbstractButton) photo.children().get(side);
          return new int[] {
            arrow.getX() + arrow.getWidth() / 2, arrow.getY() + arrow.getHeight() / 2
          };
        });
  }

  private static String photoShown(ClientGameTestContext context) {
    return context.computeOnClient(client -> ((PhotoScreen) client.gui.screen()).shownName());
  }

  private static void checkSettings(ClientGameTestContext context) {
    context.clickScreenButton("notebook.settings");
    context.waitForScreen(SettingsScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-settings");
    checkButtonsFit(context);
    context.clickScreenButton("gui.done");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  /** A book and quill with a page written: turned into a work notebook, opened, and turned back. */
  private static void checkWorkBook(ClientGameTestContext context, TestSingleplayerContext world) {
    world.getServer().runCommand("item replace entity @a hotbar.1 with writable_book");
    world.getServer().runCommand("item replace entity @a hotbar.0 with writable_book");
    context.waitFor(client -> client.player.getMainHandItem().is(Items.WRITABLE_BOOK));
    context.getInput().pressKey(options -> options.keyUse);
    waitForBook(context);
    context.getInput().typeChars("Iron");
    context.takeScreenshot("notebook-workbook-button");
    checkButtonsFit(context);
    context.clickScreenButton("notebook.workbook.convert");
    context.waitForScreen(null);
    context.waitTicks(SETTLE_TICKS);
    check(context, pagesOnServer(world), List.of(WorkBook.PAGE, "Iron"), "the server has its page");
    context.takeScreenshot("notebook-workbook-in-hand");

    context.getInput().pressKey(options -> options.keyUse);
    context.waitForScreen(NotebookScreen.class);
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(null);

    context.getInput().holdKey(options -> options.keyShift);
    context.waitTicks(SETTLE_TICKS);
    context.getInput().pressKey(options -> options.keyUse);
    waitForBook(context);
    context.getInput().releaseKey(options -> options.keyShift);
    context.waitTicks(SETTLE_TICKS);
    // Its own page is not there to be spoiled: this goes to the player's.
    context.getInput().typeChars("!");
    context.takeScreenshot("notebook-workbook-page");
    context.clickScreenButton("gui.done");
    context.waitForScreen(null);
    context.waitTicks(SETTLE_TICKS);
    check(context, pagesOnServer(world), List.of(WorkBook.PAGE, "Iron!"), "still a work notebook");

    context.getInput().holdKey(options -> options.keyShift);
    context.waitTicks(SETTLE_TICKS);
    context.getInput().pressKey(options -> options.keyUse);
    waitForBook(context);
    context.getInput().releaseKey(options -> options.keyShift);
    context.waitTicks(SETTLE_TICKS);
    context.clickScreenButton("notebook.workbook.revert");
    context.waitForScreen(null);
    context.waitTicks(SETTLE_TICKS);
    check(context, pagesOnServer(world), List.of("Iron!"), "a plain book again");
    world.getServer().runCommand("clear @a");
    context.waitTicks(SETTLE_TICKS);
  }

  /** Vanilla's book screen, or Scribble's when the test runs with it. */
  private static void waitForBook(ClientGameTestContext context) {
    context.waitFor(client -> client.gui.screen() instanceof WorkBookScreen);
    context.waitTicks(SETTLE_TICKS);
  }

  private static List<String> pagesOnServer(TestSingleplayerContext world) {
    return world
        .getServer()
        .computeOnServer(
            server ->
                server
                    .getPlayerList()
                    .getPlayers()
                    .getFirst()
                    .getMainHandItem()
                    .getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY)
                    .getPages(false)
                    .toList());
  }

  /** From Coordinates: the dark book and the plain look, remembered, and the book again. */
  private static void checkPlainLook(ClientGameTestContext context) {
    // The board drawn before, so its lines are kept from one look to the other.
    click(context, guiPoint(context, NotebookScreen::boardsRow));
    switchLook(context);
    check(context, savedSettings(context).look(), Look.DARK_BOOK, "the dark book is saved");
    showEverySection(context, "notebook-dark");
    switchLook(context);
    check(context, savedSettings(context).look(), Look.PLAIN, "the plain look is saved");
    showEverySection(context, "notebook-plain");
    switchLook(context);
    check(context, savedSettings(context).look(), Look.BOOK, "the book look is saved");
    click(context, guiPoint(context, NotebookScreen::placesRow));
  }

  /** Ends with the boards on screen. */
  private static void showEverySection(ClientGameTestContext context, String name) {
    context.takeScreenshot(name + "-board");
    checkButtonsFit(context);
    click(context, guiPoint(context, NotebookScreen::placesRow));
    context.takeScreenshot(name + "-places");
    click(context, guiPoint(context, NotebookScreen::notesRow));
    context.takeScreenshot(name + "-notes");
    click(context, guiPoint(context, NotebookScreen::boardsRow));
    click(context, guiPoint(context, screen -> screen.cardCentre(1, 0)));
    context.waitForScreen(CardEditScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot(name + "-card-editor");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  /** The look is the first button of the settings. */
  static void switchLook(ClientGameTestContext context) {
    context.clickScreenButton("notebook.settings");
    context.waitForScreen(SettingsScreen.class);
    context.waitTicks(SETTLE_TICKS);
    click(
        context,
        point(
            context,
            SettingsScreen.class,
            settings -> {
              AbstractButton look = (AbstractButton) settings.children().getFirst();
              return new int[] {
                look.getX() + look.getWidth() / 2, look.getY() + look.getHeight() / 2
              };
            }));
    context.clickScreenButton("gui.done");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  /** Clicks the icon of the sidebar's open row and picks the first item found. */
  private static void pickOpenIcon(ClientGameTestContext context, String search) {
    click(context, guiPoint(context, NotebookScreen::openIcon));
    context.waitForScreen(ItemPickerScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.getInput().typeChars(search);
    context.waitTicks(SETTLE_TICKS);
    click(context, point(context, ItemPickerScreen.class, picker -> picker.itemCentre(0)));
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  /** With one note on the first corkboard: a second one, empty and with an icon, and back. */
  private static void checkNoteBoards(ClientGameTestContext context) {
    checkButtonsFit(context);
    click(context, guiPoint(context, NotebookScreen::newNoteBoardRow));
    context.waitForScreen(TextPromptScreen.class);
    context.getInput().typeChars("Trips");
    context.clickScreenButton(ICON_KEY);
    context.waitForScreen(ItemPickerScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.getInput().typeChars("spyglass");
    context.waitTicks(SETTLE_TICKS);
    click(context, point(context, ItemPickerScreen.class, picker -> picker.itemCentre(0)));
    context.waitForScreen(TextPromptScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-new-note-board");
    checkButtonsFit(context);
    context.clickScreenButton("gui.done");
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
    checkShown(context, NotebookScreen::shownNoteBoard, 1, "the new corkboard is shown");
    checkShown(
        context,
        screen -> screen.shownNotebook().noteBoards().get(1),
        new NoteBoard("Trips", TRIPS_ICON, List.of()),
        "with its name and icon, empty");
    context.takeScreenshot("notebook-second-note-board");
    click(context, guiPoint(context, NotebookScreen::shareNotesButton));
    context.waitForScreen(ShareScreen.class);
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    click(context, guiPoint(context, screen -> screen.noteBoardRow(0)));
    checkShown(context, NotebookScreen::shownNoteBoard, 0, "a click shows the first again");
  }

  /**
   * Every button of the screen shown has room for its whole text (else vanilla slides it), stays
   * inside the window and covers no other, in English and in Spanish, at the window's size and at
   * the smallest GUIs a player gets.
   */
  static void checkButtonsFit(ClientGameTestContext context) {
    context.runOnClient(
        client -> {
          Screen screen = client.gui.screen();
          Language english = Language.getInstance();
          int width = screen.width;
          int height = screen.height;
          for (String language : List.of("en_us", "es_es")) {
            Language.inject(
                ClientLanguage.loadFrom(
                    client.getResourceManager(), List.of("en_us", language), false));
            screen.resize(width, height);
            checkButtons(client, screen, language);
            for (int[] size : SMALL_GUIS) {
              screen.resize(size[0], size[1]);
              checkButtons(client, screen, language);
            }
            screen.resize(width, height);
          }
          Language.inject(english);
          screen.resize(width, height);
        });
    context.waitTicks(SETTLE_TICKS);
  }

  private static void checkButtons(Minecraft client, Screen screen, String language) {
    List<AbstractButton> buttons = new ArrayList<>();
    for (var child : screen.children()) {
      // Square and wordless ones show an item, a colour or a face; their text is only the tooltip.
      if (child instanceof AbstractButton button
          // A checkbox cuts its own label.
          && !(button instanceof PaperCheckbox)
          // Vanilla's page arrows show no text.
          && !(button instanceof PageButton)
          // Nor do Scribble's own, when the test runs with it.
          && !button.getClass().getName().startsWith("me.chrr.scribble.")
          && button.visible
          && button.getWidth() != button.getHeight()
          && !WORDLESS.contains(button.getClass().getSimpleName())) {
        buttons.add(button);
      }
    }
    for (AbstractButton button : buttons) {
      String what =
          "\"%s\" in %s, %s at %dx%d: "
              .formatted(
                  button.getMessage().getString(),
                  screen.getClass().getSimpleName(),
                  language,
                  screen.width,
                  screen.height);
      int text = client.font.width(button.getMessage());
      if (text > button.getWidth() - 2 * VANILLA_TEXT_MARGIN) {
        throw new AssertionError(what + text + " px of text, " + button.getWidth() + " wide");
      }
      if (button.getX() < 0 || button.getRight() > screen.width) {
        throw new AssertionError(what + "outside the window");
      }
      for (AbstractButton other : buttons) {
        if (other != button
            && other.getX() < button.getRight()
            && button.getX() < other.getRight()
            && other.getY() < button.getBottom()
            && button.getY() < other.getBottom()) {
          throw new AssertionError(what + "covers \"" + other.getMessage().getString() + "\"");
        }
      }
    }
  }

  /** The layout stored in the game folder's settings file. */
  private static PlacesLayout savedLayout(ClientGameTestContext context) {
    return savedSettings(context).placesLayout();
  }

  private static Settings savedSettings(ClientGameTestContext context) {
    Path file =
        context.computeOnClient(
            client -> client.gameDirectory.toPath().resolve(StoragePaths.SETTINGS_FILE));
    try {
      return SettingsFile.load(file);
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }

  /**
   * Opens the icon picker from the card editor, searches {@code query} and picks the first item
   * shown (which must be a diamond item); returns its id. Also reports the search's cost.
   */
  private static String pickIcon(ClientGameTestContext context, String query) {
    context.clickScreenButton(ICON_KEY);
    context.waitForScreen(ItemPickerScreen.class);
    context.waitTicks(SETTLE_TICKS);
    context.getInput().typeChars(query);
    context.waitTicks(SETTLE_TICKS);
    String first =
        context.computeOnClient(client -> ((ItemPickerScreen) client.gui.screen()).shownItem(0));
    if (first == null || !first.contains("diamond")) {
      context.takeScreenshot("failed");
      throw new AssertionError(
          "searching \"" + query + "\" must show diamond items first: " + first);
    }
    context.takeScreenshot("notebook-icon-search");
    checkButtonsFit(context);
    checkPickerList(context);
    measureSearch(context, query);
    click(context, point(context, ItemPickerScreen.class, picker -> picker.itemCentre(0)));
    context.waitForScreen(CardEditScreen.class);
    return first;
  }

  /**
   * The picker lists only items this world has enabled, and a resize keeps its scroll (only a new
   * search goes back to the top). Leaves the list unfiltered.
   */
  private static void checkPickerList(ClientGameTestContext context) {
    context.runOnClient(
        client -> {
          ItemPickerScreen picker = (ItemPickerScreen) client.gui.screen();
          int items = picker.search("");
          FeatureFlagSet enabled = client.level.enabledFeatures();
          for (int match = 0; match < items; match++) {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(picker.shownItem(match)));
            if (!item.isEnabled(enabled)) {
              throw new AssertionError("the picker lists a disabled item: " + item);
            }
          }
          picker.mouseScrolled(0, 0, 0, PICKER_SCROLL);
          int scrolled = picker.scrolledRow();
          if (scrolled == 0) {
            throw new AssertionError("the picker did not scroll");
          }
          picker.resize(picker.width, picker.height);
          if (picker.scrolledRow() != scrolled) {
            throw new AssertionError("a resize moved the picker to row " + picker.scrolledRow());
          }
          picker.search("d");
          if (picker.scrolledRow() != 0) {
            throw new AssertionError("a new search must show the top of the list");
          }
        });
  }

  /** Average time of one keystroke's search over every item; leaves {@code query} searched. */
  private static void measureSearch(ClientGameTestContext context, String query) {
    context.runOnClient(
        client -> {
          ItemPickerScreen picker = (ItemPickerScreen) client.gui.screen();
          int items = picker.search("");
          for (int run = 0; run < WARM_SEARCHES; run++) {
            picker.search(SEARCHES[run % SEARCHES.length]);
          }
          long start = System.nanoTime();
          for (int run = 0; run < MEASURED_SEARCHES; run++) {
            picker.search(SEARCHES[run % SEARCHES.length]);
          }
          long each = (System.nanoTime() - start) / MEASURED_SEARCHES;
          report("icon search over %d items: %.1f µs per keystroke", items, each / NANOS_PER_MICRO);
          picker.search(query);
        });
  }

  /** Each stored colour names a vanilla dye colour, and there is one for every vanilla dye. */
  private static void checkDyesAreVanillas(ClientGameTestContext context) {
    for (Dye dye : DYES) {
      DyeColor vanilla = DyeColor.byName(dye.id(), null);
      check(
          context,
          vanilla == null ? null : vanilla.getSerializedName(),
          dye.id(),
          "the dye " + dye + " is a vanilla dye colour");
    }
    check(context, DyeColor.values().length, DYES.length, "every vanilla dye colour has a Dye");
  }

  /** Closes the notebook and the pause menu (the world runs again), then runs a command. */
  private static void closeAndRun(
      ClientGameTestContext context, TestSingleplayerContext world, String command) {
    context.setScreen(() -> null);
    context.waitTicks(SETTLE_TICKS);
    world.getServer().runCommand(command);
    context.waitTicks(SETTLE_TICKS);
  }

  /**
   * Puts the player (a spectator, so it does not fall) at X 800, Y 64 and {@code z}; integer
   * coordinates are block centres, so the block position is exactly those numbers.
   */
  private static void teleport(
      ClientGameTestContext context, TestSingleplayerContext world, int z) {
    world.getServer().runCommand("tp @a " + PLACE_X + " " + PLACE_Y + " " + z);
    context.waitFor(
        client ->
            client.player != null
                && client.player.getBlockX() == PLACE_X
                && client.player.getBlockY() == PLACE_Y
                && client.player.getBlockZ() == z);
    context.waitTicks(SETTLE_TICKS);
  }

  /**
   * A note's text box shows no character counter under it (it would cover the colours), yet still
   * stops at the limit: typing past it is cut. Leaves the note editor without saving.
   */
  private static void checkTextLimit(ClientGameTestContext context) {
    context.clickScreenButton(ADD_NOTE_KEY);
    context.waitForScreen(NoteEditScreen.class);
    String nearlyFull = "x".repeat(NotebookLimits.MAX_NOTE_TEXT_LENGTH - 2);
    context.runOnClient(client -> noteBox(client).setValue(nearlyFull));
    context.getInput().typeChars("abcd");
    context.waitTicks(SETTLE_TICKS);
    check(
        context,
        context.computeOnClient(client -> noteBox(client).getValue()),
        nearlyFull + "ab",
        "typing past the note's limit is cut");
    context.takeScreenshot("notebook-note-at-limit");
    checkButtonsFit(context);
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  private static MultiLineEditBox noteBox(Minecraft client) {
    for (var child : client.gui.screen().children()) {
      if (child instanceof MultiLineEditBox box) {
        return box;
      }
    }
    throw new AssertionError("the note editor has no text box");
  }

  private static List<Place> placesShown(ClientGameTestContext context) {
    return context.computeOnClient(client -> notebookScreen(client).shownNotebook().places());
  }

  static void openFromPauseMenu(ClientGameTestContext context) {
    context.setScreen(() -> new PauseScreen(true));
    context.waitTicks(SETTLE_TICKS);
    context.clickScreenButton(PAUSE_BUTTON_KEY);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  /** Where the notebook of whoever plays this test is, in a world of theirs. */
  static Path ownFile(ClientGameTestContext context, TestWorldSave save) {
    return StoragePaths.playerFile(
        save.getSaveDirectory().resolve("data"),
        context.computeOnClient(client -> client.player.getUUID()));
  }

  static void newBoard(ClientGameTestContext context, String name) {
    click(context, guiPoint(context, NotebookScreen::newBoardRow));
    type(context, TextPromptScreen.class, name);
  }

  private static void addColumn(ClientGameTestContext context, String name) {
    context.clickScreenButton(ADD_COLUMN_KEY);
    type(context, TextPromptScreen.class, name);
  }

  static void addCard(ClientGameTestContext context, int column, String title) {
    click(context, guiPoint(context, screen -> screen.addCardButton(column)));
    type(context, CardEditScreen.class, title);
  }

  /** Types into the form that opened, then Enter, back to the notebook. */
  static void type(ClientGameTestContext context, Class<? extends Screen> form, String text) {
    context.waitForScreen(form);
    context.getInput().typeChars(text);
    context.getInput().pressKey(InputConstants.KEY_RETURN);
    context.waitForScreen(NotebookScreen.class);
    context.waitTicks(SETTLE_TICKS);
  }

  static NotebookScreen notebookScreen(Minecraft client) {
    if (client.gui.screen() instanceof NotebookScreen screen) {
      return screen;
    }
    throw new AssertionError("the notebook must be open, found " + client.gui.screen());
  }

  static int[] guiPoint(ClientGameTestContext context, Function<NotebookScreen, int[]> at) {
    int[] point = context.computeOnClient(client -> at.apply(notebookScreen(client)));
    if (point == null) {
      throw new AssertionError("nothing to click there");
    }
    return point;
  }

  /** A GUI point given by the open screen, which must be a {@code type}. */
  static <S extends Screen> int[] point(
      ClientGameTestContext context, Class<S> type, Function<S, int[]> at) {
    return context.computeOnClient(client -> at.apply(type.cast(client.gui.screen())));
  }

  static void click(ClientGameTestContext context, int[] gui) {
    moveTo(context, gui);
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(SETTLE_TICKS);
  }

  static void drag(ClientGameTestContext context, int[] from, int[] to) {
    drag(context, from, to, null);
  }

  /** Drags, with a screenshot just before letting go. */
  private static void drag(
      ClientGameTestContext context, int[] from, int[] to, @Nullable String screenshot) {
    moveTo(context, from);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTick();
    moveTo(context, new int[] {(from[0] + to[0]) / 2, (from[1] + to[1]) / 2});
    context.waitTick();
    moveTo(context, to);
    context.waitTick();
    if (screenshot != null) {
      context.takeScreenshot(screenshot);
    }
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTicks(SETTLE_TICKS);
  }

  /** Moves the cursor to a GUI point (window pixels are the cursor's space). */
  static void moveTo(ClientGameTestContext context, int[] gui) {
    double[] window =
        context.computeOnClient(
            client -> {
              Window frame = client.getWindow();
              double scaleX = (double) frame.getScreenWidth() / frame.getGuiScaledWidth();
              double scaleY = (double) frame.getScreenHeight() / frame.getGuiScaledHeight();
              return new double[] {(gui[0] + 0.5) * scaleX, (gui[1] + 0.5) * scaleY};
            });
    context.getInput().setCursorPos(window[0], window[1]);
    context.waitTick();
  }

  private static Board boardShown(ClientGameTestContext context, int board) {
    return context.computeOnClient(
        client -> notebookScreen(client).shownNotebook().boards().get(board));
  }

  static List<String> cardTitles(Board board, int column) {
    return board.columns().get(column).cards().stream().map(Card::title).toList();
  }

  static <T> void checkShown(
      ClientGameTestContext context, Function<NotebookScreen, T> actual, T expected, String what) {
    check(
        context,
        context.computeOnClient(client -> actual.apply(notebookScreen(client))),
        expected,
        what);
  }

  static <T> void check(ClientGameTestContext context, T actual, T expected, String what) {
    if (!expected.equals(actual)) {
      context.takeScreenshot("failed");
      throw new AssertionError(what + ": expected " + expected + ", found " + actual);
    }
  }

  private static List<StickyNote> notesShown(ClientGameTestContext context) {
    return context.computeOnClient(
        client -> notebookScreen(client).shownNotebook().noteBoards().getFirst().notes());
  }

  /** The note limit spread over a wide corkboard, a few of them in view. */
  private static Notebook spreadNotes() {
    List<StickyNote> notes = new ArrayList<>();
    for (int note = 0; note < NotebookLimits.MAX_NOTES; note++) {
      notes.add(
          new StickyNote(
              "Note " + note + "\nBring 3 stacks of logs and a lot more words to wrap",
              DYES[note % DYES.length],
              note % NOTE_GRID_COLUMNS * NOTE_STRIDE_X,
              note / NOTE_GRID_COLUMNS * NOTE_STRIDE_Y));
    }
    return new Notebook(List.of(), List.of(new NoteBoard("", "", notes)));
  }

  /** The note limit piled up in the corner, all of them in view: the most a frame can draw. */
  private static Notebook piledNotes() {
    List<StickyNote> notes = new ArrayList<>();
    for (int note = 0; note < NotebookLimits.MAX_NOTES; note++) {
      notes.add(
          new StickyNote(
              "Note " + note + "\nBring 3 stacks of logs and a lot more words to wrap",
              DYES[note % DYES.length],
              note * PILE_STEP % PILE_SIZE,
              note * PILE_STEP / PILE_SIZE % PILE_SIZE));
    }
    return new Notebook(List.of(), List.of(new NoteBoard("", "", notes)));
  }

  /**
   * The note limit as "+ New note" lays notes when none is moved: a short diagonal of eight places,
   * each later note right on top of an earlier one.
   */
  private static Notebook stackedNotes() {
    List<StickyNote> notes = new ArrayList<>();
    for (int note = 0; note < NotebookLimits.MAX_NOTES; note++) {
      int place = NEW_NOTE_OFFSET + note % NEW_NOTE_PLACES * NEW_NOTE_STEP;
      notes.add(new StickyNote("Note " + note, DYES[note % DYES.length], place, place));
    }
    return new Notebook(List.of(), List.of(new NoteBoard("", "", notes)));
  }

  /** A notebook at the card limit: one board, its 500 cards spread over {@code columns}. */
  static Notebook fullNotebook(int columns) {
    List<Column> list = new ArrayList<>();
    int perColumn = NotebookLimits.MAX_CARDS_PER_BOARD / columns;
    for (int column = 0; column < columns; column++) {
      List<Card> cards = new ArrayList<>();
      for (int card = 0; card < perColumn; card++) {
        // Every other card has 5 to 10 subtasks, each shown on its own line.
        List<Subtask> subtasks = new ArrayList<>();
        if (card % 2 == 0) {
          for (int subtask = 0; subtask < MIN_SUBTASKS + card % SUBTASK_SPREAD; subtask++) {
            subtasks.add(new Subtask("Step " + subtask + " of the plan", subtask % 3 == 0));
          }
        }
        cards.add(
            new Card(
                "Card " + column + "-" + card + " with a title long enough to wrap",
                "Some notes about it\nX 120 Y 64 Z -340, bring 3 stacks of logs",
                card % 3 == 0,
                DYES[card % DYES.length],
                FULL_ICONS[card % FULL_ICONS.length],
                subtasks));
      }
      list.add(new Column("Column " + column, cards));
    }
    return new Notebook(List.of(new Board("Full board", list)), List.of());
  }

  /**
   * The 500-card notebook with every card linked to one of {@link #MEASURED_PLACES} places around
   * the player, in the overworld: each card and place row shows a distance.
   */
  private static Notebook linkedNotebook() {
    List<Place> places = new ArrayList<>();
    for (int place = 0; place < MEASURED_PLACES; place++) {
      places.add(
          new Place(
              "p" + place,
              "Place " + place + " with a long name",
              place * PLACE_SPREAD - MEASURED_PLACES,
              PLACE_Y,
              MEASURED_PLACES - place * PLACE_SPREAD,
              Place.OVERWORLD,
              FULL_ICONS[place % FULL_ICONS.length],
              DYES[place % DYES.length]));
    }
    Board full = fullNotebook(WIDE_COLUMNS).boards().getFirst();
    List<Column> columns = new ArrayList<>();
    int linked = 0;
    for (Column column : full.columns()) {
      List<Card> cards = new ArrayList<>();
      for (Card card : column.cards()) {
        cards.add(
            new Card(
                card.title(),
                card.text(),
                card.done(),
                card.color(),
                card.icon(),
                card.subtasks(),
                "p" + linked++ % MEASURED_PLACES));
      }
      columns.add(new Column(column.title(), cards));
    }
    return new Notebook(List.of(new Board(full.title(), columns)), List.of(), places);
  }

  /**
   * Reports one frame's extract when the player has just moved to another block, so every visible
   * distance is remade (the dearest frame with places).
   */
  private static void measureMoving(ClientGameTestContext context, String name) {
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          double[] frame = extractCost(client, screen, screen::forgetDistances);
          report(
              "%s, player moving every frame: frame %.1f µs, %.0f bytes allocated per frame"
                  + " (vanilla render states included)",
              name, frame[0], frame[1]);
          // Climbing or falling (Y only) changes no distance: nothing is remade.
          LocalPlayer player = client.player;
          double x = player.getX();
          double y = player.getY();
          double z = player.getZ();
          int[] step = {0};
          double[] climbing =
              extractCost(client, screen, () -> player.setPos(x, y + (step[0]++ & 1), z));
          player.setPos(x, y, z);
          report(
              "%s, player climbing every frame: frame %.1f µs, %.0f bytes allocated per frame"
                  + " (vanilla render states included)",
              name, climbing[0], climbing[1]);
        });
  }

  /**
   * Shows {@code notebook} and reports the layout rebuild and one frame's extract: time and bytes
   * allocated on the render thread, averaged after warming up.
   */
  private static void measure(
      ClientGameTestContext context, String name, Notebook notebook, boolean scrollDown) {
    context.runOnClient(
        client -> {
          NotebookScreen screen = notebookScreen(client);
          long start = System.nanoTime();
          for (int run = 0; run < MEASURED_REFRESHES; run++) {
            screen.replaceNotebook(run % 2 == 0 ? notebook : Notebook.EMPTY);
          }
          screen.replaceNotebook(notebook);
          long refresh = (System.nanoTime() - start) / (MEASURED_REFRESHES + 1);
          if (scrollDown) {
            int[] card = screen.cardCentre(0, 0);
            screen.mouseScrolled(card[0], card[1], 0.0, SCROLL_TO_MIDDLE);
          }
          double[] frame = extractCost(client, screen, NO_MOVE);
          report(
              "%s at %dx%d GUI: layout rebuild %.0f µs (wrapping items not seen before), frame"
                  + " %.1f µs, %.0f bytes allocated per frame (vanilla render states included)",
              name,
              client.getWindow().getGuiScaledWidth(),
              client.getWindow().getGuiScaledHeight(),
              refresh / NANOS_PER_MICRO,
              frame[0],
              frame[1]);
          reportBackground(client, screen);
        });
    context.waitTicks(SETTLE_TICKS);
  }

  /** Reports what drawing the open book behind the notebook takes, not part of the frames above. */
  private static void reportBackground(Minecraft client, Screen screen) {
    long nanos = 0;
    for (int frame = 0; frame < WARM_FRAMES + MEASURED_FRAMES; frame++) {
      GuiGraphicsExtractor graphics = new GuiGraphicsExtractor(client, new GuiRenderState(), 0, 0);
      long start = System.nanoTime();
      screen.extractBackground(graphics, 0, 0, 0.0F);
      nanos += frame < WARM_FRAMES ? 0 : System.nanoTime() - start;
    }
    report("book background: %.1f µs per frame", nanos / NANOS_PER_MICRO / MEASURED_FRAMES);
  }

  /**
   * Average extract time (µs) and bytes allocated per frame, after warming up; {@code beforeFrame}
   * runs before each frame, outside the timing.
   */
  static double[] extractCost(Minecraft client, Screen screen, Runnable beforeFrame) {
    int mouseX = 0;
    int mouseY = 0;
    for (int frame = 0; frame < WARM_FRAMES; frame++) {
      screen.extractRenderState(
          new GuiGraphicsExtractor(client, new GuiRenderState(), mouseX, mouseY),
          mouseX,
          mouseY,
          0.0F);
    }
    com.sun.management.ThreadMXBean threads =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    long thread = Thread.currentThread().threadId();
    long nanos = 0;
    long bytesBefore = threads.getThreadAllocatedBytes(thread);
    long statesBytes = 0;
    long beforeBytes = 0;
    for (int frame = 0; frame < MEASURED_FRAMES; frame++) {
      long beforeRun = threads.getThreadAllocatedBytes(thread);
      beforeFrame.run();
      beforeBytes += threads.getThreadAllocatedBytes(thread) - beforeRun;
      long beforeState = threads.getThreadAllocatedBytes(thread);
      GuiGraphicsExtractor graphics =
          new GuiGraphicsExtractor(client, new GuiRenderState(), mouseX, mouseY);
      statesBytes += threads.getThreadAllocatedBytes(thread) - beforeState;
      long start = System.nanoTime();
      screen.extractRenderState(graphics, mouseX, mouseY, 0.0F);
      nanos += System.nanoTime() - start;
    }
    long bytes = threads.getThreadAllocatedBytes(thread) - bytesBefore - statesBytes - beforeBytes;
    return new double[] {
      nanos / NANOS_PER_MICRO / MEASURED_FRAMES, (double) bytes / MEASURED_FRAMES
    };
  }

  static void report(String format, Object... arguments) {
    System.out.println(REPORT_PREFIX + String.format(Locale.ROOT, format, arguments));
  }
}
