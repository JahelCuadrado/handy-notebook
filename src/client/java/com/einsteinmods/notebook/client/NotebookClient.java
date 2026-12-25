package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.network.LandmarkAnswerPayload;
import com.einsteinmods.notebook.network.LiveUpdatePayload;
import com.einsteinmods.notebook.network.OwnNotebookAnswerPayload;
import com.einsteinmods.notebook.network.ReceivedNotesPayload;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Consumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Client entrypoint: the pause menu button, the hooks that keep each world's notebook in its place,
 * the receiving end of sharing (shares received, {@code /handynotebook accept}) and the live boards
 * ({@link LiveClient}). The work notebook is in {@link WorkBookButton}. Nothing runs per tick or
 * frame while the notebook is closed, but the check of two keys per tick ({@link QuickPlaces},
 * {@link Pins}), the drawing of what is pinned to the screen, a component lookup per frame while an
 * item's tooltip shows and vanilla's own choice of model for a book and quill: four checks per
 * screen opened, one per screenshot taken, one call per world started, stopped or left, one per
 * share received or accepted, and one per message about a live board.
 */
public final class NotebookClient implements ClientModInitializer {
  public static final String MOD_ID = "handynotebook";

  private static final NotebookStore STORE = new NotebookStore();
  private static final IncomingShares INCOMING = new IncomingShares(STORE);
  private static final SettingsStore SETTINGS = new SettingsStore();
  private static final LiveClient LIVE = new LiveClient(STORE, SETTINGS);
  private static final Photos PHOTOS = new Photos(LIVE.albums());
  private static final QuickPlaces QUICK_PLACES = new QuickPlaces(STORE);
  private static final Pins PINS = new Pins(STORE, SETTINGS, LIVE.pins());
  private static final ScreenshotLine SCREENSHOTS =
      new ScreenshotLine(LIVE, QUICK_PLACES, PHOTOS, SETTINGS);

  /** Opens the notebook of the current world or server; closing it returns to {@code parent}. */
  public static void openNotebook(Minecraft minecraft, @Nullable Screen parent) {
    SETTINGS.load(minecraft);
    STORE.open(minecraft);
    LIVE.greet();
    PHOTOS.release(); // Kept if the game left the world with one of the notebook's dialogs open.
    minecraft.gui.setScreen(new NotebookScreen(parent, STORE, LIVE, SETTINGS, PHOTOS));
  }

  /** Client GameTest hook: handles {@code payload} as if the server had sent it. */
  public static void receiveShare(Minecraft minecraft, ReceivedNotesPayload payload) {
    INCOMING.received(minecraft, payload);
  }

  /** Client GameTest hook: handles {@code payload} as if the server had sent it. */
  public static void receiveLive(Minecraft minecraft, LiveUpdatePayload payload) {
    LIVE.received(minecraft, payload);
  }

  /**
   * {@code Minecraft#handleGlobalKeyPress} is about to take a screenshot.
   *
   * @return whether it must not: Notebook takes it when the key goes up, or saves the place
   */
  public static boolean screenshotKeyDown(
      Minecraft minecraft, InputConstants.Key key, boolean controlDown) {
    return QUICK_PLACES.screenshotKeyDown(minecraft, key, controlDown);
  }

  /** {@code Screenshot#grab} was called: what to call with its result in place of {@code told}. */
  public static Consumer<Component> screenshotTaken(Consumer<Component> told) {
    return SCREENSHOTS.tellToo(Minecraft.getInstance(), told);
  }

  /** Client GameTest hook: the number in the last screenshot's chat buttons, or 0. */
  public static int lastShot() {
    return SCREENSHOTS.lastShot();
  }

  /** Client GameTest hook: the number in the last chat button of a screenshot, or 0. */
  public static int lastPhotoOffer() {
    return LIVE.albums().lastOffer();
  }

  /** Client GameTest hook: the number in the last invitation's chat button, or 0 without any. */
  public static int lastInvitation() {
    return LIVE.lastInvitation();
  }

  /** Client GameTest hook: left, top, width and height of each pin shown on the game screen. */
  public static int[][] pinBounds(Minecraft minecraft) {
    return PINS.bounds(minecraft);
  }

  /** Client GameTest hook: GUI position of a pin's see-through button. */
  public static int[] pinClearButton(Minecraft minecraft, int index) {
    return PINS.clearButton(minecraft, index);
  }

  /** Client GameTest hook: what draws the pins on the game screen, to measure it. */
  public static HudElement pins() {
    return PINS;
  }

  @Override
  public void onInitializeClient() {
    ClientTickEvents.END_CLIENT_TICK.register(QUICK_PLACES::tick);
    ClientTickEvents.END_CLIENT_TICK.register(PINS::tick);
    ClientTickEvents.END_CLIENT_TICK.register(client -> LIVE.pins().tick());
    PINS.register();
    ScreenEvents.AFTER_INIT.register(PauseMenuButton::addTo);
    ScreenEvents.AFTER_INIT.register(WorkBookButton::addTo);
    ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> STORE.screenOpened(client));
    ItemTooltipCallback.EVENT.register(
        (stack, context, type, lines) -> WorkBookButton.addName(stack, lines));
    ServerLifecycleEvents.SERVER_STARTED.register(STORE::worldStarted);
    ServerLifecycleEvents.SERVER_STOPPED.register(STORE::worldStopped);
    ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> STORE.disconnected(client));
    ClientPlayConnectionEvents.JOIN.register(
        (handler, sender, client) -> {
          SETTINGS.load(client);
          STORE.joined(client);
          INCOMING.joined();
          LIVE.joined();
          SCREENSHOTS.joined();
          QUICK_PLACES.joined();
        });
    ScreenEvents.AFTER_INIT.register(
        (client, screen, width, height) -> {
          if (LiveClient.isNotebooks(screen)) {
            ScreenEvents.remove(screen).register(removed -> LIVE.screenClosed(client));
          }
        });
    ClientPlayNetworking.registerGlobalReceiver(
        OwnNotebookAnswerPayload.TYPE,
        (payload, context) -> {
          if (STORE.answered(context.client(), payload)
              && context.client().gui.screen() instanceof NotebookScreen screen) {
            screen.liveChanged(true);
          }
        });
    ClientPlayNetworking.registerGlobalReceiver(
        LandmarkAnswerPayload.TYPE, (payload, context) -> QUICK_PLACES.answered(payload));
    ClientPlayNetworking.registerGlobalReceiver(
        LiveUpdatePayload.TYPE, (payload, context) -> LIVE.received(context.client(), payload));
    ClientPlayNetworking.registerGlobalReceiver(
        ReceivedNotesPayload.TYPE,
        (payload, context) -> INCOMING.received(context.client(), payload));
    ClientCommandRegistrationCallback.EVENT.register(
        (dispatcher, buildContext) ->
            AcceptShareCommand.register(dispatcher, INCOMING, LIVE, SCREENSHOTS));
  }
}
