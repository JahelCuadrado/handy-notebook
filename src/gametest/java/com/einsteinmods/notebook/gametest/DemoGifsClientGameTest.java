package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.LiveBoardsClientGameTest.ALEX;
import static com.einsteinmods.notebook.gametest.LiveBoardsClientGameTest.asPlayer;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.notebookScreen;

import com.einsteinmods.notebook.client.CardEditScreen;
import com.einsteinmods.notebook.client.NoteEditScreen;
import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.NotebookScreen;
import com.einsteinmods.notebook.client.PhotoScreen;
import com.einsteinmods.notebook.client.PlaceEditScreen;
import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.LiveCard;
import com.einsteinmods.notebook.core.LiveColumn;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NoteBoard;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.StickyNote;
import com.einsteinmods.notebook.core.StoredBoard;
import com.einsteinmods.notebook.core.Subtask;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Dev only, never in the jar nor in {@code build}: records the mod page's clips with {@code
 * ./gradlew --no-daemon recordDemoGifs}, in a normally generated world (a village and mountains of
 * a fixed seed), with real input under a drawn pointer. One screenshot per frame goes to {@code
 * -Dnotebook.demoFramesDir} ({@code <dir>/<clip>/0000.png}...); {@code
 * src/gametest/encode-demo-gifs.sh} makes a clip of each folder. While recording, every other
 * client GameTest skips itself ({@link #recording}).
 */
public final class DemoGifsClientGameTest implements FabricClientGameTest {
  private static final String FRAMES_PROPERTY = "notebook.demoFramesDir";

  /** The only clip to record ({@code -PdemoClip=always-in-sight}); every one without it. */
  private static final String CLIP_PROPERTY = "notebook.demoClip";

  private static final String PINNED_CLIP = "always-in-sight";
  private static final String SEED = "2026";
  private static final String BOARD = "village-board";
  private static final String ALBUM = "world-album";
  private static final int SEARCH_CHUNKS = 100;
  private static final int BIOME_BLOCKS = 4000;
  private static final int SETTLE_TICKS = 100;
  private static final int POINTER_FRAMES = 7;
  private static final int DRAG_FRAMES = 10;
  private static final int NEW_NOTE = 3;
  private static final int TOAST_TICKS = 140;
  private static final int PHOTO_WIDTH = 1120;
  private static final int PHOTO_HEIGHT = 630;
  private static final int CHAT_LINE_ABOVE_BOTTOM = 45;

  /** Pointer drawn while recording, one string per GUI pixel row ('#' outline, '.' fill). */
  private static final String[] CURSOR_ROWS = {
    "#", "##", "#.#", "#..#", "#...#", "#....#", "#.....#", "#..####", "#.#", "##", "#",
  };

  private static final int CURSOR_OUTLINE = 0xFF000000;
  private static final int CURSOR_FILL = 0xFFFFFFFF;

  private static volatile boolean cursorShown;

  private final List<BufferedImage> photos = new ArrayList<>();
  private @Nullable Path clip;
  private int frame;
  private int alexChanges;

  /** Where the camera stands and what it looks at. */
  private record View(double x, double y, double z, double atX, double atY, double atZ, int time) {}

  /** Whether this run records the clips (the other client GameTests then skip). */
  static boolean recording() {
    return System.getProperty(FRAMES_PROPERTY) != null;
  }

  private static boolean pinnedOnly() {
    return PINNED_CLIP.equals(System.getProperty(CLIP_PROPERTY));
  }

  @Override
  public void runTest(ClientGameTestContext context) {
    if (!recording()) {
      return;
    }
    Path frames = Path.of(System.getProperty(FRAMES_PROPERTY));
    context.runOnClient(
        client ->
            ScreenEvents.AFTER_INIT.register(
                (minecraft, screen, width, height) ->
                    ScreenEvents.afterExtract(screen)
                        .register(DemoGifsClientGameTest::drawCursor)));
    TestWorldSave save;
    UUID self;
    List<View> views;
    try (TestSingleplayerContext world =
        context
            .worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(SEED))
            .create()) {
      save = world.getWorldSave();
      self = context.computeOnClient(client -> client.player.getUUID());
      for (String command :
          List.of(
              "gamemode spectator @p",
              "weather clear",
              "gamerule advance_time false",
              "gamerule advance_weather false")) {
        world.getServer().runCommand(command);
      }
      views = world.getServer().computeOnServer(server -> views(server.overworld()));
      for (View view : pinnedOnly() ? List.<View>of() : views) {
        // The second view is the one photographed on camera.
        if (view != views.get(1)) {
          look(context, world, view);
          photos.add(photo(context, frames));
        }
      }
    }
    seed(save, self);
    try (TestSingleplayerContext world = save.open()) {
      look(context, world, views.getFirst());
      context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
      alwaysInSight(context, frames);
      if (pinnedOnly()) {
        return;
      }
      oneClickAway(context, frames);
      planYourBuilds(context, frames);
      stickyNotes(context, frames);
      coordinates(context, frames);
      together(context, world, frames);
      quickPlaces(context, world, frames, views.get(2));
      sharedAlbum(context, world, frames, views.get(1));
      otherLook(context, frames, "dark-pages");
      otherLook(context, frames, "plain-look");
    }
  }

  // ---------------------------------------------------------------------------------------------
  // The world.

  private static List<View> views(ServerLevel level) {
    BlockPos village =
        Objects.requireNonNull(
            level.findNearestMapStructure(
                StructureTags.VILLAGE, BlockPos.ZERO, SEARCH_CHUNKS, false));
    BlockPos peaks = biome(level, village, List.of(Biomes.JAGGED_PEAKS, Biomes.FROZEN_PEAKS));
    BlockPos grove = biome(level, village, List.of(Biomes.CHERRY_GROVE, Biomes.FLOWER_FOREST));
    System.out.println("Demo views: " + village + " " + peaks + " " + grove);
    return List.of(
        around(level, village, 26, -26, 14, 0, 6000),
        around(level, peaks, 60, 60, 10, -20, 1000),
        around(level, grove, -24, -24, 12, 0, 6000),
        around(level, village, -26, -26, 14, 0, 11800),
        around(level, peaks, 60, -60, 10, -20, 6000),
        around(level, grove, -24, 24, 12, 0, 6000));
  }

  private static BlockPos biome(
      ServerLevel level,
      BlockPos near,
      List<net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome>> any) {
    var found =
        level.findClosestBiome3d(
            biome -> any.stream().anyMatch(biome::is), near, BIOME_BLOCKS, 32, 64);
    return found == null ? near.offset(200, 0, 200) : found.getFirst();
  }

  /**
   * From {@code dx}, {@code dz} blocks away and {@code above} the ground there, looking {@code aim}
   * blocks over the place's own ground.
   */
  private static View around(
      ServerLevel level, BlockPos at, int dx, int dz, int above, int aim, int time) {
    int x = at.getX() + dx;
    int z = at.getZ() + dz;
    int ground = ground(level, at.getX(), at.getZ());
    int eye = Math.max(ground(level, x, z), ground) + above;
    return new View(x, eye, z, at.getX(), ground + 2 + aim, at.getZ(), time);
  }

  private static int ground(ServerLevel level, int x, int z) {
    level.getChunk(x >> 4, z >> 4);
    return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
  }

  private static void look(
      ClientGameTestContext context, TestSingleplayerContext world, View view) {
    world.getServer().runCommand("time set " + view.time());
    world
        .getServer()
        .runCommand(
            String.format(
                Locale.ROOT,
                "tp @p %.1f %.1f %.1f facing %.1f %.1f %.1f",
                view.x(),
                view.y(),
                view.z(),
                view.atX(),
                view.atY(),
                view.atZ()));
    context.waitTicks(SETTLE_TICKS);
    world.getConnection().waitForChunksRender();
    context.waitTicks(SETTLE_TICKS);
  }

  private BufferedImage photo(ClientGameTestContext context, Path frames) {
    context.getInput().pressKey(InputConstants.KEY_F1);
    context.waitTicks(2);
    Path file =
        context.takeScreenshot(
            TestScreenshotOptions.of("photo-" + photos.size())
                .disableCounterPrefix()
                .withDestinationDir(frames.resolveSibling("demo-photos")));
    context.getInput().pressKey(InputConstants.KEY_F1);
    context.waitTicks(2);
    try {
      BufferedImage full = ImageIO.read(file.toFile());
      BufferedImage small =
          new BufferedImage(PHOTO_WIDTH, PHOTO_HEIGHT, BufferedImage.TYPE_INT_RGB);
      Graphics2D graphics = small.createGraphics();
      graphics.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      graphics.drawImage(full, 0, 0, PHOTO_WIDTH, PHOTO_HEIGHT, null);
      graphics.dispose();
      return small;
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }

  /** The save gets a board and an album of this player's, with Alex on both. */
  private void seed(TestWorldSave save, UUID self) {
    List<LiveUpdate.Member> alex =
        List.of(new LiveUpdate.Member(ALEX, "Alex", LiveRole.EDIT, false));
    List<LivePhoto> taken = new ArrayList<>();
    Path data = save.getSaveDirectory().resolve("data/notebook");
    try {
      Path folder = data.resolve("photos").resolve(ALBUM);
      Files.createDirectories(folder);
      long now = System.currentTimeMillis();
      for (int index = 0; index < photos.size(); index++) {
        String id = "photo-" + index;
        boolean mine = index % 2 == 0;
        taken.add(
            new LivePhoto(
                id, mine ? self : ALEX, mine ? "Steve" : "Alex", now - 86_400_000L * (index + 1)));
        ImageIO.write(photos.get(index), "jpg", folder.resolve(id + ".jpg").toFile());
      }
      ListTag boards = new ListTag();
      boards.add(
          new ByteArrayTag(
              new StoredBoard(BOARD, self, "Steve", alex, 1, villageBoard(self)).write()));
      boards.add(
          new ByteArrayTag(
              new StoredBoard(
                      ALBUM,
                      self,
                      "Steve",
                      alex,
                      1,
                      LiveContent.ofPhotos("Our world", "minecraft:spyglass", taken))
                  .write()));
      CompoundTag root = new CompoundTag();
      root.putInt("version", 1);
      root.put("boards", boards);
      root.put("notices", new ListTag());
      NbtIo.writeCompressed(root, data.resolve("live_boards.dat"));
    } catch (IOException exception) {
      throw new AssertionError("cannot prepare " + data, exception);
    }
  }

  private static LiveContent villageBoard(UUID self) {
    return new LiveContent(
        "Village",
        "minecraft:bell",
        List.of(
            new LiveColumn(
                "todo",
                "To do",
                List.of(
                    live("wall", "Village wall", Dye.GRAY, "minecraft:stone_bricks", self),
                    live("trades", "Trading hall", Dye.LIME, "minecraft:emerald", null),
                    live("golems", "Iron farm", null, "minecraft:iron_ingot", null))),
            new LiveColumn(
                "doing",
                "Doing",
                List.of(
                    live("bridge", "Bridge to the river", Dye.ORANGE, "minecraft:oak_slab", ALEX))),
            new LiveColumn(
                "done",
                "Done",
                List.of(live("beds", "Beds for everyone", null, "minecraft:red_bed", null)))),
        List.of());
  }

  private static LiveCard live(
      String id, String title, @Nullable Dye color, String icon, @Nullable UUID person) {
    return new LiveCard(
        id,
        new Card(
            title,
            "",
            id.equals("beds"),
            color,
            icon,
            List.of(),
            "",
            person == null ? List.of() : List.of(person)));
  }

  private static Notebook notebook(BlockPos here) {
    Board castle =
        new Board(
            "Castle",
            "minecraft:stone_bricks",
            List.of(
                new Column(
                    "To do",
                    List.of(
                        new Card(
                            "Main gate",
                            "",
                            false,
                            Dye.LIGHT_BLUE,
                            "minecraft:iron_door",
                            List.of(
                                subtask("Portcullis", false),
                                subtask("Two towers", false),
                                subtask("Banners", false))),
                        new Card(
                            "Moat", "", false, Dye.BLUE, "minecraft:water_bucket", List.of()))),
                new Column(
                    "Doing",
                    List.of(
                        new Card(
                            "Great hall",
                            "",
                            false,
                            Dye.ORANGE,
                            "minecraft:lantern",
                            List.of(subtask("Floor", true), subtask("Chandelier", false))))),
                new Column(
                    "Done",
                    List.of(
                        new Card(
                            "Clear the hill",
                            "",
                            true,
                            null,
                            "minecraft:iron_shovel",
                            List.of())))));
    return new Notebook(
        List.of(castle),
        List.of(
            new NoteBoard(
                "Ideas",
                "",
                List.of(
                    new StickyNote("Ask Alex for slime balls", Dye.LIME, 24, 20),
                    new StickyNote("Paint the bedroom ceiling", Dye.PINK, 150, 34),
                    new StickyNote(
                        "Next: End City!\nBring 2 shulker boxes", Dye.YELLOW, 40, 130)))),
        List.of(
            place("home", "Home", here.offset(-140, 0, 60), "minecraft:red_bed"),
            place("mine", "Diamond mine", here.offset(320, 0, -210), "minecraft:diamond"),
            place("grove", "Cherry grove", here.offset(-560, 0, -480), "minecraft:cherry_sapling"),
            place("monument", "Monument", here.offset(1240, 0, 700), "minecraft:sea_lantern")));
  }

  private static Subtask subtask(String text, boolean done) {
    return new Subtask(text, done, null);
  }

  private static Place place(String id, String name, BlockPos at, String icon) {
    return new Place(id, name, at.getX(), 70, at.getZ(), Place.OVERWORLD, icon, null);
  }

  // ---------------------------------------------------------------------------------------------
  // The clips.

  /** A card, a note and a place pinned, seen while flying and arranged over the inventory. */
  private void alwaysInSight(ClientGameTestContext context, Path frames) {
    ownNotebook(context);
    rest(context, 1);
    start(frames, PINNED_CLIP);
    hold(context, 6);
    pinAt(context, screen -> screen.cardCentre(1, 0), screen -> screen.cardPin(1, 0));
    clickAt(context, NotebookScreen::notesRow);
    hold(context, 1);
    pinAt(context, screen -> screen.noteCentre(2), screen -> screen.notePin(2));
    clickAt(context, NotebookScreen::placesRow);
    hold(context, 1);
    pinAt(context, screen -> screen.placeRowCentre(0), screen -> screen.placePin(0));
    context.setScreen(() -> null);
    hold(context, 6);
    // Backwards, so the village stays in view.
    context.getInput().holdKey(options -> options.keyDown);
    hold(context, 12);
    context.getInput().releaseKey(options -> options.keyDown);
    hold(context, 2);
    centre(context);
    context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
    hold(context, 5);
    int[] note = context.computeOnClient(NotebookClient::pinBounds)[1];
    int width = context.computeOnClient(client -> client.getWindow().getGuiScaledWidth());
    dragGui(
        context,
        new int[] {note[0] + 20, note[1] + note[3] / 2},
        new int[] {width - note[2] + 16, note[3] / 2 + 4});
    hold(context, 4);
    toGui(
        context,
        context.computeOnClient(client -> NotebookClient.pinClearButton(client, 2)),
        POINTER_FRAMES);
    hold(context, 2);
    press(context);
    hold(context, 6);
    context.setScreen(() -> null);
    hold(context, 14);
  }

  /** Points at a thing, so its pin comes out, and clicks the pin. */
  private void pinAt(
      ClientGameTestContext context,
      Function<NotebookScreen, int[]> thing,
      Function<NotebookScreen, int[]> pin) {
    toGui(context, at(context, thing), POINTER_FRAMES);
    hold(context, 1);
    clickAt(context, pin);
    hold(context, 4);
  }

  /** Off camera: opens the notebook of someone who has played for a while, nothing pinned. */
  private static void ownNotebook(ClientGameTestContext context) {
    context.setScreen(() -> new PauseScreen(true));
    context.waitTicks(5);
    context.clickScreenButton("notebook.button");
    context.waitForScreen(NotebookScreen.class);
    context.runOnClient(
        client -> notebookScreen(client).replaceNotebook(notebook(client.player.blockPosition())));
  }

  private void oneClickAway(ClientGameTestContext context, Path frames) {
    ownNotebook(context);
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(PauseScreen.class);
    context.setScreen(() -> null);
    centre(context);

    start(frames, "one-click-away");
    hold(context, 8);
    context.setScreen(() -> new PauseScreen(true));
    hold(context, 8);
    toButton(context, "notebook.button");
    hold(context, 4);
    press(context);
    context.waitForScreen(NotebookScreen.class);
    hold(context, 22);
  }

  private void planYourBuilds(ClientGameTestContext context, Path frames) {
    rest(context, 1);
    start(frames, "plan-your-builds");
    hold(context, 6);
    clickAt(context, screen -> screen.addCardButton(0));
    context.waitForScreen(CardEditScreen.class);
    hold(context, 3);
    type(context, "Roof garden");
    hold(context, 4);
    toButton(context, "notebook.save");
    press(context);
    context.waitForScreen(NotebookScreen.class);
    hold(context, 8);
    clickAt(context, screen -> screen.subtaskBox(0, 0, 0));
    hold(context, 5);
    clickAt(context, screen -> screen.subtaskBox(0, 0, 1));
    hold(context, 6);
    drag(context, screen -> screen.cardCentre(0, 0), screen -> screen.cardCentre(1, 0));
    hold(context, 8);
    clickAt(context, screen -> screen.subtaskBox(1, 1, 1));
    hold(context, 6);
    drag(context, screen -> screen.cardCentre(1, 1), screen -> screen.cardCentre(2, 0));
    hold(context, 18);
  }

  private void stickyNotes(ClientGameTestContext context, Path frames) {
    toGui(context, at(context, NotebookScreen::notesRow), 1);
    press(context);
    context.waitTicks(5);
    rest(context, 1);
    start(frames, "sticky-notes");
    hold(context, 8);
    toButton(context, "notebook.note.add");
    press(context);
    context.waitForScreen(NoteEditScreen.class);
    hold(context, 3);
    type(context, "Breed the horses");
    hold(context, 4);
    toButton(context, "notebook.save");
    press(context);
    context.waitForScreen(NotebookScreen.class);
    hold(context, 6);
    drag(
        context,
        screen -> screen.noteCentre(NEW_NOTE),
        screen -> new int[] {screen.noteCentre(1)[0] + 40, screen.noteCentre(2)[1]});
    hold(context, 18);
  }

  private void coordinates(ClientGameTestContext context, Path frames) {
    toGui(context, at(context, NotebookScreen::placesRow), 1);
    press(context);
    context.waitTicks(5);
    rest(context, 1);
    start(frames, "coordinates");
    hold(context, 10);
    clickAt(context, NotebookScreen::addPlaceButton);
    context.waitForScreen(PlaceEditScreen.class);
    hold(context, 3);
    type(context, "Village");
    toButton(context, "notebook.place.my_position");
    press(context);
    hold(context, 8);
    toButton(context, "notebook.save");
    press(context);
    context.waitForScreen(NotebookScreen.class);
    hold(context, 12);
    clickAt(context, NotebookScreen::placesLayoutButton);
    hold(context, 20);
  }

  private void together(ClientGameTestContext context, TestSingleplayerContext world, Path frames) {
    toGui(context, at(context, NotebookScreen::boardsRow), 1);
    press(context);
    context.waitTicks(5);
    toGui(context, at(context, screen -> screen.liveBoardRow(0)), 1);
    press(context);
    context.waitFor(client -> notebookScreen(client).shownLiveBoard() != null);
    asPlayer(world, ALEX, new LiveRequest.View(BOARD));
    rest(context, 1);
    alexAt(context, world, "done", "beds", 30, 60);
    context.waitTicks(20);
    start(frames, "together");
    hold(context, 6);
    glideAlex(context, world, "todo", "trades", 80, 70, 40, 12);
    alex(world, new BoardChange.MoveCard("trades", "doing", ""));
    alexAt(context, world, "doing", "trades", 40, 12);
    hold(context, 12);
    drag(context, screen -> screen.cardCentre(0, 0), screen -> screen.cardCentre(1, 0));
    rest(context, POINTER_FRAMES);
    glideAlex(context, world, "doing", "bridge", 90, 40, 102, 30);
    alex(world, new BoardChange.TickCard("bridge", true));
    hold(context, 5);
    alex(world, new BoardChange.MoveCard("bridge", "done", ""));
    alexAt(context, world, "done", "bridge", 102, 30);
    hold(context, 18);
    asPlayer(world, ALEX, new LiveRequest.Unview());
  }

  /** A screenshot of a spot, saved from the chat and found in the notebook. */
  private void quickPlaces(
      ClientGameTestContext context, TestSingleplayerContext world, Path frames, View view) {
    screenshot(context, world, frames, view, "quick-places");
    pressInChat(
        context,
        Component.literal("[").append(Component.translatable("notebook.quick.view")).append("] ["),
        Component.translatable("notebook.quick.place"));
    hold(context, 14);
    context.setScreen(() -> new PauseScreen(true));
    context.waitTicks(3);
    context.clickScreenButton("notebook.button");
    context.waitForScreen(NotebookScreen.class);
    hold(context, 3);
    clickAt(context, NotebookScreen::placesRow);
    rest(context, POINTER_FRAMES);
    hold(context, 18);
  }

  /** From the notebook to a view of the world, where the clip starts with a screenshot. */
  private void screenshot(
      ClientGameTestContext context,
      TestSingleplayerContext world,
      Path frames,
      View view,
      String name) {
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(PauseScreen.class);
    context.setScreen(() -> null);
    look(context, world, view);
    context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
    centre(context);
    start(frames, name);
    hold(context, 6);
    context.getInput().pressKey(options -> options.keyScreenshot);
    context.waitTicks(10);
    hold(context, 12);
    context.setScreen(() -> new ChatScreen("", false));
    hold(context, 4);
  }

  /** Presses {@code button} of the newest chat line, which has {@code before} on its left. */
  private void pressInChat(ClientGameTestContext context, Component before, Component button) {
    int[] middle =
        context.computeOnClient(
            client ->
                new int[] {
                  4 + client.font.width(before) + client.font.width(button) / 2,
                  client.getWindow().getGuiScaledHeight() - CHAT_LINE_ABOVE_BOTTOM
                });
    toGui(context, middle, POINTER_FRAMES);
    hold(context, 5);
    press(context);
    context.waitTicks(10);
  }

  private void sharedAlbum(
      ClientGameTestContext context, TestSingleplayerContext world, Path frames, View view) {
    screenshot(context, world, frames, view, "shared-album");
    pressInChat(
        context,
        Component.literal("[")
            .append(Component.translatable("notebook.quick.view"))
            .append("] [")
            .append(Component.translatable("notebook.quick.place"))
            .append("] · ")
            .append(Component.translatable("notebook.album.offer", " ")),
        Component.literal("[Our world]"));
    hold(context, 14);
    // Off camera: the toast goes away.
    context.waitTicks(TOAST_TICKS);
    context.setScreen(() -> new PauseScreen(true));
    context.waitTicks(3);
    context.clickScreenButton("notebook.button");
    context.waitForScreen(NotebookScreen.class);
    hold(context, 3);
    clickAt(context, NotebookScreen::photosRow);
    clickAt(context, screen -> screen.liveAlbumRow(0));
    rest(context, POINTER_FRAMES);
    context.waitFor(
        client ->
            notebookScreen(client).photosShown().size() == photos.size() + 1
                && notebookScreen(client).photosLoaded());
    hold(context, 12);
    clickAt(context, screen -> screen.photoCentre(2));
    context.waitForScreen(PhotoScreen.class);
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
    hold(context, 14);
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitForScreen(NotebookScreen.class);
    hold(context, 3);
    toButton(context, "notebook.album.auto.off");
    hold(context, 3);
    press(context);
    rest(context, POINTER_FRAMES);
    hold(context, 16);
  }

  /** The next look, from one frame to the next, in every section; it stays. */
  private void otherLook(ClientGameTestContext context, Path frames, String name) {
    toGui(context, at(context, NotebookScreen::boardsRow), 1);
    press(context);
    toGui(context, at(context, screen -> screen.liveBoardRow(0)), 1);
    press(context);
    rest(context, 1);
    start(frames, name);
    hold(context, 12);
    NotebookClientGameTest.switchLook(context);
    rest(context, 1);
    hold(context, 16);
    clickAt(context, NotebookScreen::notesRow);
    rest(context, POINTER_FRAMES);
    hold(context, 12);
    clickAt(context, NotebookScreen::placesRow);
    rest(context, POINTER_FRAMES);
    hold(context, 12);
    clickAt(context, NotebookScreen::photosRow);
    rest(context, POINTER_FRAMES);
    hold(context, 16);
  }

  private void alex(TestSingleplayerContext world, BoardChange change) {
    asPlayer(world, ALEX, new LiveRequest.Change(BOARD, ++alexChanges, change));
  }

  private static void alexAt(
      ClientGameTestContext context,
      TestSingleplayerContext world,
      String column,
      String card,
      int x,
      int y) {
    asPlayer(world, ALEX, new LiveRequest.Point(new Pointer(column, card, false, x, y)));
    context.waitTick();
  }

  /** Alex's mouse goes to a point of a card from another, recorded. */
  private void glideAlex(
      ClientGameTestContext context,
      TestSingleplayerContext world,
      String column,
      String card,
      int fromX,
      int fromY,
      int toX,
      int toY) {
    for (int step = 0; step <= 4; step++) {
      alexAt(
          context,
          world,
          column,
          card,
          fromX + (toX - fromX) * step / 4,
          fromY + (toY - fromY) * step / 4);
      hold(context, 2);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Recording and input.

  private void start(Path frames, String name) {
    Path folder = frames.resolve(name);
    try {
      Files.createDirectories(folder);
    } catch (IOException exception) {
      throw new AssertionError("cannot make " + folder, exception);
    }
    clip = folder;
    frame = 0;
    cursorShown = true;
  }

  private void hold(ClientGameTestContext context, int count) {
    for (int index = 0; index < count; index++) {
      context.waitTick();
      context.takeScreenshot(
          TestScreenshotOptions.of(String.format(Locale.ROOT, "%04d", frame++))
              .disableCounterPrefix()
              .withDestinationDir(Objects.requireNonNull(clip)));
    }
  }

  private void type(ClientGameTestContext context, String text) {
    for (char letter : text.toCharArray()) {
      context.getInput().typeChars(String.valueOf(letter));
      hold(context, 1);
    }
  }

  private static void press(ClientGameTestContext context) {
    context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    context.waitTick();
  }

  private void clickAt(ClientGameTestContext context, Function<NotebookScreen, int[]> target) {
    toGui(context, at(context, target), POINTER_FRAMES);
    hold(context, 2);
    press(context);
  }

  private void drag(
      ClientGameTestContext context,
      Function<NotebookScreen, int[]> from,
      Function<NotebookScreen, int[]> to) {
    int[] end = at(context, to);
    dragGui(context, at(context, from), end);
  }

  private void dragGui(ClientGameTestContext context, int[] from, int[] end) {
    toGui(context, from, POINTER_FRAMES);
    context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
    hold(context, 1);
    toGui(context, end, DRAG_FRAMES);
    hold(context, 2);
    context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
  }

  private static int[] at(ClientGameTestContext context, Function<NotebookScreen, int[]> target) {
    return Objects.requireNonNull(
        context.computeOnClient(client -> target.apply(notebookScreen(client))));
  }

  private void toButton(ClientGameTestContext context, String key) {
    int[] target =
        context.computeOnClient(
            client -> {
              String text = Component.translatable(key).getString();
              return Objects.requireNonNull(client.gui.screen()).children().stream()
                  .filter(AbstractWidget.class::isInstance)
                  .map(AbstractWidget.class::cast)
                  .filter(widget -> widget.getMessage().getString().equals(text))
                  .findFirst()
                  .map(
                      widget ->
                          new int[] {
                            widget.getX() + widget.getWidth() / 2,
                            widget.getY() + widget.getHeight() / 2
                          })
                  .orElseThrow(() -> new AssertionError("no button " + text));
            });
    toGui(context, target, POINTER_FRAMES);
  }

  /** Leaves the mouse on an empty spot of the page, away from tooltips. */
  private void rest(ClientGameTestContext context, int steps) {
    int[] spot =
        context.computeOnClient(
            client ->
                new int[] {
                  client.getWindow().getGuiScaledWidth() * 3 / 5,
                  client.getWindow().getGuiScaledHeight() * 5 / 6
                });
    toGui(context, spot, steps);
  }

  private static void centre(ClientGameTestContext context) {
    context.getInput().setCursorPos(PHOTO_WIDTH / 2.0, PHOTO_HEIGHT * 0.8);
  }

  /** Eases the mouse to a GUI point; with one step it jumps there, unrecorded. */
  private void toGui(ClientGameTestContext context, int[] gui, int steps) {
    double[] path =
        context.computeOnClient(
            client -> {
              Window window = client.getWindow();
              return new double[] {
                client.mouseHandler.getScaledXPos(window)
                    * window.getScreenWidth()
                    / window.getGuiScaledWidth(),
                client.mouseHandler.getScaledYPos(window)
                    * window.getScreenHeight()
                    / window.getGuiScaledHeight(),
                (gui[0] + 0.5) * window.getScreenWidth() / window.getGuiScaledWidth(),
                (gui[1] + 0.5) * window.getScreenHeight() / window.getGuiScaledHeight()
              };
            });
    for (int step = 1; step <= steps; step++) {
      double t = step / (double) steps;
      double eased = t * t * (3 - 2 * t);
      context
          .getInput()
          .setCursorPos(
              path[0] + (path[2] - path[0]) * eased, path[1] + (path[3] - path[1]) * eased);
      if (steps == 1) {
        context.waitTick();
      } else {
        hold(context, 1);
      }
    }
  }

  /** The recorded pointer: an arrow at the mouse, over everything the screen drew. */
  private static void drawCursor(Screen screen, GuiGraphicsExtractor graphics) {
    int mouseX = graphics.mouseX();
    int mouseY = graphics.mouseY();
    if (!cursorShown) {
      return;
    }
    graphics.nextStratum();
    for (int row = 0; row < CURSOR_ROWS.length; row++) {
      String pixels = CURSOR_ROWS[row];
      for (int column = 0; column < pixels.length(); column++) {
        int color = pixels.charAt(column) == '#' ? CURSOR_OUTLINE : CURSOR_FILL;
        graphics.fill(mouseX + column, mouseY + row, mouseX + column + 1, mouseY + row + 1, color);
      }
    }
  }
}
