package com.einsteinmods.notebook.gametest;

import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.SETTLE_TICKS;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.check;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.click;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.moveTo;
import static com.einsteinmods.notebook.gametest.NotebookClientGameTest.ownFile;

import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.PhotoScreen;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.Place;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Saving places without opening the notebook: a screenshot's chat line, with real clicks (seeing it
 * and saving where it was taken, though the player moved on), and the key, which saves once however
 * long it is held. The same block is never saved twice. Each place is on disk at once.
 */
public final class QuickPlacesClientGameTest implements FabricClientGameTest {
  private static final String KEY = "key.handynotebook.save_place";
  private static final int X = 800;
  private static final int Y = 200;
  private static final int CHAT_LEFT = 4;

  /** From the bottom of the screen to the middle of the newest chat line. */
  private static final int NEWEST_LINE = 45;

  @Override
  public void runTest(ClientGameTestContext context) {
    if (DemoGifsClientGameTest.recording()) {
      return;
    }
    try (TestSingleplayerContext world = context.worldBuilder().create()) {
      world.getConnection().waitForChunksRender();
      Path file = ownFile(context, world.getWorldSave());
      world.getServer().runCommand("gamemode spectator @a");
      fromTheChat(context, world, file);
      withTheKey(context, world, file);
    }
  }

  private static void fromTheChat(
      ClientGameTestContext context, TestSingleplayerContext world, Path file) {
    teleport(context, world, 0);
    context.getInput().pressKey(options -> options.keyScreenshot);
    context.waitFor(client -> NotebookClient.lastShot() != 0);
    context.waitTicks(SETTLE_TICKS);
    check(context, NotebookClient.lastPhotoOffer(), 0, "no album to offer");
    teleport(context, world, 50);

    context.setScreen(() -> new ChatScreen("", false));
    context.waitTicks(SETTLE_TICKS);
    moveTo(context, button(context, "notebook.quick.place", "[View] ["));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-quick-line");
    click(context, button(context, "notebook.quick.view", "["));
    context.waitForScreen(PhotoScreen.class);
    context.waitFor(client -> ((PhotoScreen) client.gui.screen()).loaded());
    context.takeScreenshot("notebook-quick-view");
    context.getInput().pressKey(InputConstants.KEY_ESCAPE);
    context.waitFor(client -> client.gui.screen() == null);

    context.setScreen(() -> new ChatScreen("", false));
    context.waitTicks(SETTLE_TICKS);
    click(context, button(context, "notebook.quick.place", "[View] ["));
    context.waitTicks(SETTLE_TICKS);
    context.takeScreenshot("notebook-quick-saved");
    List<Place> places = read(file).places();
    check(context, places.stream().map(Place::z).toList(), List.of(0), "where it was taken");
    check(context, places.getFirst().name(), biome(context, 0), "named after its biome");
    int shot = context.computeOnClient(client -> NotebookClient.lastShot());
    context.runOnClient(
        client -> client.player.connection.sendCommand("handynotebook place " + shot));
    context.waitTicks(SETTLE_TICKS);
    check(context, read(file).places(), places, "a second click saves nothing");
    context.setScreen(() -> null);
  }

  private static void withTheKey(
      ClientGameTestContext context, TestSingleplayerContext world, Path file) {
    KeyMapping key =
        context.computeOnClient(
            client ->
                Arrays.stream(client.options.keyMappings)
                    .filter(mapping -> mapping.getName().equals(KEY))
                    .findFirst()
                    .orElseThrow());
    check(context, key.isUnbound(), true, "no key until the player chooses one");
    InputConstants.Key chosen = InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_J);
    bind(context, key, chosen);
    try {
      teleport(context, world, 100);
      context.getInput().holdKey(key);
      context.waitTicks(SETTLE_TICKS);
      context.takeScreenshot("notebook-quick-key");
      check(context, positions(file), List.of(0, 100), "the key saves where the player stands");
      teleport(context, world, 150);
      // What the keyboard does while a key is held (KeyboardHandler#keyPress, a repeat).
      context.runOnClient(client -> KeyMapping.click(chosen));
      context.waitTicks(SETTLE_TICKS);
      check(context, positions(file), List.of(0, 100), "holding it saves once");
      context.getInput().releaseKey(key);
      context.waitTicks(SETTLE_TICKS);
      context.getInput().pressKey(key);
      context.waitTicks(SETTLE_TICKS);
      context.getInput().pressKey(key);
      context.waitTicks(SETTLE_TICKS);
      check(context, positions(file), List.of(0, 100, 150), "each press, but never a block twice");
      List<String> names = read(file).places().stream().map(Place::name).toList();
      check(context, names.stream().distinct().count(), 3L, "every name is different: " + names);
    } finally {
      bind(context, key, InputConstants.UNKNOWN);
    }
  }

  private static void bind(
      ClientGameTestContext context, KeyMapping key, InputConstants.Key chosen) {
    context.runOnClient(
        client -> {
          key.setKey(chosen);
          KeyMapping.resetMapping();
        });
  }

  /** The middle of a button of the newest chat line, after {@code before}. */
  private static int[] button(ClientGameTestContext context, String key, String before) {
    return context.computeOnClient(
        client ->
            new int[] {
              CHAT_LEFT
                  + client.font.width(before)
                  + client.font.width(Component.translatable(key)) / 2,
              client.getWindow().getGuiScaledHeight() - NEWEST_LINE
            });
  }

  private static String biome(ClientGameTestContext context, int z) {
    return context.computeOnClient(
        client ->
            Component.translatable(
                    client
                        .level
                        .getBiome(new BlockPos(X, Y, z))
                        .unwrapKey()
                        .orElseThrow()
                        .identifier()
                        .toLanguageKey("biome"))
                .getString());
  }

  private static void teleport(
      ClientGameTestContext context, TestSingleplayerContext world, int z) {
    world.getServer().runCommand("tp @a " + X + " " + Y + " " + z);
    context.waitFor(client -> client.player.getBlockX() == X && client.player.getBlockZ() == z);
    world.getConnection().waitForChunksRender();
  }

  private static List<Integer> positions(Path file) {
    return read(file).places().stream().map(Place::z).toList();
  }

  private static Notebook read(Path file) {
    try {
      return NotebookFile.load(file, Instant.now()).notebook();
    } catch (IOException exception) {
      throw new AssertionError("cannot read " + file, exception);
    }
  }
}
