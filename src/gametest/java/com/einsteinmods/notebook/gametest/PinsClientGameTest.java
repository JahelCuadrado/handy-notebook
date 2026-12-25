package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.SETTLE_TICKS;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.addCard;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.check;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.checkButtonsFit;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.click;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.drag;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.guiPoint;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.moveTo;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.newBoard;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.openFromPauseMenu;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.ownFile;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.report;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.switchLook;

import com.einsteinmods.notebook.client.CardEditScreen;
import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.SettingsScreen;
import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.NoteBoard;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.Pin;
import com.einsteinmods.notebook.core.PinPaper;
import com.einsteinmods.notebook.core.Pinned;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.StickyNote;
import com.einsteinmods.notebook.core.Subtask;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

/**
 * Cards and notes pinned to the game screen, with the real mouse: pinned with their icon, shown as
 * soon as the player joins, dragged and closed over the inventory, the chat and the pause menu,
 * hidden with a key, and on disk at once. Also measures a frame of them.
 */
public final class PinsClientGameTest implements FabricClientGameTest {
  private static final String KEY = "key.handynotebook.toggle_pins";
  private static final int MARGIN = 4;
  private static final int FRAMES = 2_000;
  private static final double NANOS_PER_MICRO = 1_000.0;

  @Override
  public void runTest(ClientGameTestContext context) {
    if (DemoGifsClientGameTest.recording()) {
      return;
    }
    TestWorldSave save;
    Path file;
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      save = world.getWorldSave();
      file = ownFile(context, save);
      measure(context, "nothing pinned");
      pinWithTheIcon(context, file);
    }
    write(file, fullOfPins());
    try (TestSingleplayerContext world = save.open()) {
      world.getConnection().waitForChunksRender();
      context.waitTicks(SETTLE_TICKS);
      check(context, bounds(context).length, Pin.MAX, "shown on joining, the notebook never open");
      context.takeScreenshot("notebook-pins-game");
      measure(context, "5 pinned");
      arrange(context, file);
      notesAndPlaces(context, file);
      hide(context);
      looks(context);
      foldedSection(context);
      atTheUsualSize(context);
    }
  }

  private static void pinWithTheIcon(ClientGameTestContext context, Path file) {
    openFromPauseMenu(context);
    newBoard(context, "Base");
    addCard(context, 0, "Beacon");
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-icon-card");
    int[] pin = guiPoint(context, screen -> screen.cardPin(0, 0));
    click(context, pin);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-icon-pinned");
    check(context, shown(context), 1, "one click pins it, the card never opened");
    click(context, pin);
    check(context, shown(context), 0, "another unpins it");
    click(context, pin);
    click(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitForScreen(CardEditScreen.class);
    checkButtonsFit(context);
    context.getInput().typeChars("!");
    context.clickScreenButton("notebook.save");
    context.waitForScreen(NotebookScreen.class);
    context.setScreen(() -> null);
    context.waitTicks(SETTLE_TICKS);
    check(context, bounds(context).length, 1, "the edited card is still on the game screen");
    check(context, bounds(context)[0][0], MARGIN, "at the left edge");
    check(
        context,
        read(file).pinned().stream().map(Pinned::pin).toList(),
        List.of(new Pin(0, 0)),
        "and on disk");
  }

  /** What is pinned in the notebook open now, or shown on the game screen. */
  private static int shown(ClientGameTestContext context) {
    context.waitTicks(SETTLE_TICKS);
    return bounds(context).length;
  }

  /** A note and a place, from their own sections; two pins are free. */
  private static void notesAndPlaces(ClientGameTestContext context, Path file) {
    int before = bounds(context).length;
    openFromPauseMenu(context);
    click(context, guiPoint(context, NotebookScreen::notesRow));
    moveTo(context, guiPoint(context, screen -> screen.noteCentre(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-icon-note");
    click(context, guiPoint(context, screen -> screen.notePin(0)));
    check(context, shown(context), before - 1, "the note is unpinned with its icon");
    click(context, guiPoint(context, screen -> screen.notePin(0)));
    check(context, shown(context), before, "and pinned again");
    click(context, guiPoint(context, NotebookScreen::placesRow));
    moveTo(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-icon-place");
    click(context, guiPoint(context, screen -> screen.placePin(0)));
    check(context, shown(context), before + 1, "a place is pinned from its row");
    moveTo(context, new int[] {1, 1});
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-icon-place-pinned");
    click(context, guiPoint(context, NotebookScreen::placesLayoutButton));
    click(context, guiPoint(context, screen -> screen.placePin(0)));
    check(context, shown(context), before, "and unpinned from its tile");
    click(context, guiPoint(context, screen -> screen.placePin(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-icon-tile");
    click(context, guiPoint(context, NotebookScreen::placesLayoutButton));
    context.setScreen(() -> null);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-place-game");
    int[][] pins = bounds(context);
    int longest = context.computeOnClient(client -> client.font.width("99999 blocks · North-west"));
    check(context, pins[pins.length - 1][2] > longest, true, "a far place's distance fits whole");
    check(context, read(file).itemPins().size(), 1, "the place's pin is on disk");
  }

  private static void arrange(ClientGameTestContext context, Path file) {
    context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
    context.waitTicks(SETTLE_TICKS);
    int[] first = bounds(context)[0];
    moveTo(context, new int[] {first[0] + 30, first[1] + 10});
    context.takeScreenshot("notebook-pins-inventory");
    drag(context, new int[] {first[0] + 30, first[1] + 10}, new int[] {first[0] + 47, 120});
    int[] moved = bounds(context)[0];
    check(context, moved[0], first[0] + 17, "dragged sideways");
    check(context, moved[1], 110 + first[1] - MARGIN, "dragged down");
    context.takeScreenshot("notebook-pins-dragged");
    check(context, read(file).pinned().getFirst().pin().x() > 0, true, "the new spot is on disk");
    drag(context, new int[] {moved[0] + 30, moved[1] + 10}, new int[] {5, 5});
    check(
        context, Arrays.toString(Arrays.copyOf(bounds(context)[0], 2)), "[4, 4]", "never outside");

    int[] clear = context.computeOnClient(client -> NotebookClient.pinClearButton(client, 0));
    click(context, clear);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-clear-inventory");
    check(context, papers(file).getFirst(), PinPaper.CLEAR, "see-through, on disk");
    drag(context, new int[] {30, 14}, new int[] {40, 14});
    check(context, papers(file).getFirst(), PinPaper.CLEAR, "moving it keeps its paper");
    click(context, context.computeOnClient(client -> NotebookClient.pinClearButton(client, 0)));
    check(context, papers(file).getFirst(), PinPaper.DEFAULT, "and solid again");

    List<String> before = titles(file);
    click(context, close(context, 0));
    check(context, bounds(context).length, Pin.MAX - 1, "closed with its cross");
    check(context, titles(file), before, "the card itself stays in the notebook");
    check(context, read(file).pinned().size(), Pin.MAX - 1, "unpinned on disk");

    context.setScreen(() -> new ChatScreen("", false));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-chat");
    click(context, close(context, 0));
    check(context, bounds(context).length, Pin.MAX - 2, "closed over the chat");

    context.setScreen(() -> new PauseScreen(true));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-pins-pause");
    int last = Pin.MAX - 3;
    int[] note = bounds(context)[last];
    drag(context, new int[] {note[0] + 10, note[1] + 10}, new int[] {note[0] - 20, note[1] + 10});
    check(context, bounds(context)[last][0], note[0] - 30, "dragged over the pause menu");
    context.setScreen(() -> null);
  }

  private static void hide(ClientGameTestContext context) {
    KeyMapping key =
        context.computeOnClient(
            client ->
                Arrays.stream(client.options.keyMappings)
                    .filter(mapping -> mapping.getName().equals(KEY))
                    .findFirst()
                    .orElseThrow());
    check(context, key.isUnbound(), true, "no key until the player chooses one");
    int shown = bounds(context).length;
    bind(context, key, InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_J));
    try {
      context.getInput().pressKey(key);
      context.waitTicks(SETTLE_TICKS);
      check(context, bounds(context).length, 0, "the key hides them");
      context.takeScreenshot("notebook-pins-hidden");
      context.getInput().pressKey(key);
      context.waitTicks(SETTLE_TICKS);
      check(context, bounds(context).length, shown, "and shows them again");
    } finally {
      bind(context, key, InputConstants.UNKNOWN);
    }
  }

  private static void foldedSection(ClientGameTestContext context) {
    openFromPauseMenu(context);
    int[] boards = guiPoint(context, NotebookScreen::boardsRow);
    int[] notes = guiPoint(context, NotebookScreen::notesRow);
    click(context, boards);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-section-folded");
    check(context, row(context, 0), false, "a click on the open section puts its rows away");
    check(
        context,
        guiPoint(context, NotebookScreen::notesRow)[1] < notes[1],
        true,
        "and the next section goes up");
    click(context, boards);
    check(context, row(context, 0), true, "another takes them out");
    click(context, boards);
    click(context, guiPoint(context, NotebookScreen::notesRow));
    click(context, guiPoint(context, NotebookScreen::boardsRow));
    check(context, row(context, 0), true, "a section always opens with its rows");
    context.setScreen(() -> null);
  }

  /** Whether the sidebar shows a board's row. */
  private static boolean row(ClientGameTestContext context, int board) {
    context.waitTicks(SETTLE_TICKS);
    return context.computeOnClient(
        client -> ((NotebookScreen) client.gui.screen()).boardRow(board) != null);
  }

  /** Pictures at GUI scale 3, where the sidebar's icons are drawn smaller. */
  private static void atTheUsualSize(ClientGameTestContext context) {
    int scale = context.computeOnClient(client -> client.options.guiScale().get());
    context.getInput().resizeWindow(1_280, 720);
    context.runOnClient(
        client -> {
          client.options.guiScale().set(3);
          client.resizeGui();
        });
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-game");
    openFromPauseMenu(context);
    context.waitTicks(SETTLE_TICKS);
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-boards");
    int[] openSection = guiPoint(context, NotebookScreen::boardsRow);
    click(context, openSection);
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-folded-pointed");
    moveTo(context, guiPoint(context, screen -> screen.cardCentre(0, 0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-folded");
    click(context, openSection);
    click(context, guiPoint(context, NotebookScreen::notesRow));
    moveTo(context, guiPoint(context, screen -> screen.noteCentre(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-notes");
    click(context, guiPoint(context, screen -> screen.notePin(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-notes-loose");
    click(context, guiPoint(context, NotebookScreen::placesRow));
    moveTo(context, guiPoint(context, screen -> screen.placeRowCentre(0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-places");
    click(context, guiPoint(context, NotebookScreen::photosRow));
    context.waitTicks(SETTLE_TICKS * 5);
    context.takeScreenshot("notebook-big-photos");
    context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
    context.waitTicks(SETTLE_TICKS);
    click(context, context.computeOnClient(client -> NotebookClient.pinClearButton(client, 0)));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-big-inventory");
    context.setScreen(() -> null);
    context.runOnClient(
        client -> {
          client.options.guiScale().set(scale);
          client.resizeGui();
        });
    context.getInput().resizeWindow(427, 240);
    context.waitTicks(SETTLE_TICKS);
  }

  private static void looks(ClientGameTestContext context) {
    switchPaper(context);
    context.takeScreenshot("notebook-pins-clear");
    for (String look : List.of("dark", "plain")) {
      openFromPauseMenu(context);
      switchLook(context);
      context.setScreen(() -> null);
      context.waitTicks(SETTLE_TICKS);
      context.takeScreenshot("notebook-pins-" + look);
    }
    openFromPauseMenu(context);
    switchLook(context);
    context.setScreen(() -> null);
    switchPaper(context);
  }

  /** The default paper, in the settings. */
  private static void switchPaper(ClientGameTestContext context) {
    openFromPauseMenu(context);
    context.clickScreenButton("notebook.settings");
    context.waitForScreen(SettingsScreen.class);
    context.waitTicks(SETTLE_TICKS);
    checkButtonsFit(context);
    context.takeScreenshot("notebook-pins-settings");
    boolean solid = context.tryClickScreenButton("notebook.pin.clear.off");
    if (!solid) {
      context.clickScreenButton("notebook.pin.clear.on");
    }
    context.setScreen(() -> null);
    context.waitTicks(SETTLE_TICKS);
  }

  /** The middle of a pin's cross. */
  private static int[] close(ClientGameTestContext context, int index) {
    int[] pin = bounds(context)[index];
    return new int[] {pin[0] + pin[2] - 6, pin[1] + 5};
  }

  private static int[][] bounds(ClientGameTestContext context) {
    return context.computeOnClient(NotebookClient::pinBounds);
  }

  private static void bind(
      ClientGameTestContext context, KeyMapping key, InputConstants.Key chosen) {
    context.runOnClient(
        client -> {
          key.setKey(chosen);
          KeyMapping.resetMapping();
        });
  }

  private static Notebook fullOfPins() {
    Place place = new Place("base-1", "Mountain base", 400, 70, -300, Place.OVERWORLD, "", null);
    List<Subtask> many = new ArrayList<>();
    for (String item :
        List.of(
            "64 Oak Planks",
            "32 Glass",
            "12 Lanterns",
            "8 Barrels",
            "3 Chests",
            "1 Bell",
            "20 Stairs",
            "16 Slabs",
            "5 Doors",
            "2 Beds",
            "40 Stone Bricks",
            "9 Torches")) {
      many.add(new Subtask(item, many.size() < 3));
    }
    Card beacon =
        new Card(
            "Beacon", "Iron from the farm first", false, Dye.RED, "minecraft:beacon", List.of());
    Card house =
        new Card(
            "Materials for the house",
            "",
            false,
            Dye.LIGHT_BLUE,
            "minecraft:oak_planks",
            many,
            place.id());
    Card plain = new Card("Feed the animals", "", true);
    StickyNote bread = new StickyNote("Buy bread from the librarian's neighbour", Dye.YELLOW, 0, 0);
    StickyNote code = new StickyNote("Portal code\n4 - 2 - 7", Dye.BLUE, 120, 0);
    Board board =
        new Board(
            "Base",
            List.of(
                new Column(
                    "To do",
                    List.of(
                        beacon.withPin(new Pin(0, 0)),
                        house.withPin(new Pin(Pin.SPAN, 1_000)),
                        plain.withPin(new Pin(0, 4_000))))));
    NoteBoard notes =
        new NoteBoard(
            "",
            "",
            List.of(bread.withPin(new Pin(0, Pin.SPAN)), code.withPin(new Pin(Pin.SPAN, 9_000))));
    return new Notebook(List.of(board), List.of(notes), List.of(place));
  }

  private static List<PinPaper> papers(Path file) {
    return read(file).pinned().stream().map(pinned -> pinned.pin().paper()).toList();
  }

  private static List<String> titles(Path file) {
    return read(file).boards().getFirst().columns().getFirst().cards().stream()
        .map(Card::title)
        .toList();
  }

  /** What the game screen's part takes, without vanilla's own HUD. */
  private static void measure(ClientGameTestContext context, String what) {
    context.runOnClient(
        client -> {
          com.sun.management.ThreadMXBean threads =
              (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
          long thread = Thread.currentThread().threadId();
          long nanos = 0;
          long bytes = 0;
          for (int frame = 0; frame < FRAMES * 2; frame++) {
            GuiGraphicsExtractor graphics =
                new GuiGraphicsExtractor(client, new GuiRenderState(), 0, 0);
            long bytesBefore = threads.getThreadAllocatedBytes(thread);
            long start = System.nanoTime();
            NotebookClient.pins().extractRenderState(graphics, DeltaTracker.ZERO);
            long took = System.nanoTime() - start;
            if (frame >= FRAMES) {
              nanos += took;
              bytes += threads.getThreadAllocatedBytes(thread) - bytesBefore;
            }
          }
          report(
              "game screen, %s: %.2f µs per frame, %.0f bytes (vanilla render states included)",
              what, nanos / NANOS_PER_MICRO / FRAMES, (double) bytes / FRAMES);
        });
  }

  private static void write(Path file, Notebook notebook) {
    try {
      NotebookFile.save(file, notebook);
    } catch (IOException exception) {
      throw new AssertionError("cannot write " + file, exception);
    }
  }

  private static Notebook read(Path file) {
    try {
      return NotebookFile.load(file, Instant.now()).notebook();
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }
}
