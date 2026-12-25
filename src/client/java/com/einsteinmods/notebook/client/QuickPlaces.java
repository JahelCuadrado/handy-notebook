package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.BiomeIcons;
import com.einsteinmods.notebook.core.Landmark;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.Spot;
import com.einsteinmods.notebook.network.LandmarkAnswerPayload;
import com.einsteinmods.notebook.network.LandmarkRequestPayload;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Saves where the player is, or was, in "My places" without opening the notebook: with a key (none
 * until the player chooses it), by holding the screenshot key (a tap still takes one, when the key
 * goes up) or from a screenshot's chat line ({@link ScreenshotLine}). The place is named after the
 * structure it is in, which only the server knows (so not on one without Notebook), or else after
 * its biome, with an icon to match; both can be changed in the notebook.
 *
 * <p>Cost: per client tick, one click counter and two fields read; per place saved, one biome
 * lookup, one small packet each way, one look through the places and one save of the notebook.
 * Client thread only.
 */
final class QuickPlaces {
  /** Its name in Controls and in {@code options.txt}. */
  static final String KEY = "key.handynotebook.save_place";

  /** The mod's keys in Controls. */
  static final KeyMapping.Category CATEGORY =
      KeyMapping.Category.register(Identifier.fromNamespaceAndPath(NotebookClient.MOD_ID, "main"));

  /** How long the key waits for the server before saving under the biome's name. */
  private static final int MAX_WAIT_TICKS = 40;

  /** How long the screenshot key is held to save the place: half a second. */
  private static final int HOLD_TICKS = 10;

  private static final int NOT_HELD = -1;

  /** Questions kept until answered; a server that never answers makes no more. */
  private static final int MAX_ASKED = 16;

  /** Where the player was, renamed when the server says which structure that is. */
  static final class Sighting {
    private final int number;
    private Spot spot;
    private boolean settled;

    private Sighting(int number, Spot spot) {
      this.number = number;
      this.spot = spot;
    }

    Spot spot() {
      return spot;
    }
  }

  private final NotebookStore store;
  private final KeyMapping key;

  /** Whether the key has been down since the last press: holding it repeats the click. */
  private boolean held;

  private final List<Sighting> asked = new ArrayList<>();
  private int lastNumber;

  /** What the key is about to save, and how much longer it waits for its name. */
  private @Nullable Sighting toSave;

  private int waitTicks;

  /** Ticks since the screenshot key went down, or {@link #NOT_HELD}. */
  private int shotTicks = NOT_HELD;

  private int shotKey;
  private boolean shotControl;

  QuickPlaces(NotebookStore store) {
    this.store = store;
    this.key =
        KeyMappingHelper.registerKeyMapping(
            new KeyMapping(KEY, InputConstants.UNKNOWN.getValue(), CATEGORY));
  }

  /** {@code ClientTickEvents.END_CLIENT_TICK}. */
  void tick(Minecraft minecraft) {
    boolean clicked = false;
    while (key.consumeClick()) {
      clicked = true;
    }
    if (clicked && !held) {
      saveHere(minecraft);
    }
    if (shotTicks != NOT_HELD) {
      tickScreenshotKey(minecraft);
    }
    held = key.isDown();
    Sighting waiting = toSave;
    if (waiting != null && (waiting.settled || --waitTicks <= 0)) {
      finish(minecraft);
    }
  }

  private void saveHere(Minecraft minecraft) {
    finish(minecraft); // One still waiting is saved as it is.
    toSave = look(minecraft);
    waitTicks = MAX_WAIT_TICKS;
  }

  /**
   * The screenshot key went down.
   *
   * @return whether the screenshot waits until the key goes up, in case it is held; not with a
   *     screen open (a picture of it is what the player wants), nor for a mouse button
   */
  boolean screenshotKeyDown(Minecraft minecraft, InputConstants.Key pressed, boolean controlDown) {
    if (minecraft.player == null
        || minecraft.gui.screen() != null
        || pressed.getType() != InputConstants.Type.KEYBOARD) {
      return false;
    }
    shotTicks = 0;
    shotKey = pressed.getValue();
    shotControl = controlDown;
    return true;
  }

  private void tickScreenshotKey(Minecraft minecraft) {
    if (!InputConstants.isKeyDown(shotKey)) {
      shotTicks = NOT_HELD;
      Screenshot.grab(minecraft, shotControl);
    } else if (++shotTicks >= HOLD_TICKS) {
      shotTicks = NOT_HELD;
      saveHere(minecraft);
    }
  }

  private void finish(Minecraft minecraft) {
    Sighting ready = toSave;
    toSave = null;
    LocalPlayer player = minecraft.player;
    if (ready != null && player != null) {
      save(minecraft, ready.spot, player::sendOverlayMessage);
    }
  }

  /** {@code ClientPlayConnectionEvents.JOIN}: what was asked in another world is forgotten. */
  void joined() {
    asked.clear();
    toSave = null;
  }

  /** Where the player stands now, its structure asked for, or null without a world. */
  @Nullable Sighting look(Minecraft minecraft) {
    Spot spot = here(minecraft);
    if (spot == null) {
      return null;
    }
    Sighting sighting = new Sighting(++lastNumber, spot);
    if (!ClientPlayNetworking.canSend(LandmarkRequestPayload.TYPE)) {
      sighting.settled = true;
      return sighting;
    }
    if (asked.size() == MAX_ASKED) {
      asked.removeFirst();
    }
    asked.add(sighting);
    ClientPlayNetworking.send(new LandmarkRequestPayload(sighting.number));
    return sighting;
  }

  /** The server said which structure a sighting is in, if any. */
  void answered(LandmarkAnswerPayload answer) {
    for (int index = 0; index < asked.size(); index++) {
      Sighting sighting = asked.get(index);
      if (sighting.number == answer.number()) {
        asked.remove(index);
        Landmark landmark = Landmark.byId(answer.landmark());
        if (landmark != null) {
          sighting.spot =
              sighting.spot.called(
                  Component.translatable(landmark.nameKey()).getString(), landmark.icon());
        }
        sighting.settled = true;
        return;
      }
    }
  }

  /** Where the player stands now, or null without a world. */
  private static @Nullable Spot here(Minecraft minecraft) {
    LocalPlayer player = minecraft.player;
    if (player == null) {
      return null;
    }
    BlockPos position = player.blockPosition();
    String dimension = player.level().dimension().identifier().toString();
    return new Spot(
        position.getX(),
        position.getY(),
        position.getZ(),
        dimension,
        name(player, dimension),
        icon(player));
  }

  /** The biome's name, or the dimension's when a modded biome has none. */
  private static String name(LocalPlayer player, String dimension) {
    return player
        .level()
        .getBiome(player.blockPosition())
        .unwrapKey()
        .map(biome -> Util.makeDescriptionId("biome", biome.identifier()))
        .filter(Language.getInstance()::has)
        .map(Component::translatable)
        .map(Component::getString)
        .orElseGet(() -> Looks.dimension(dimension).getString());
  }

  private static String icon(LocalPlayer player) {
    return player
        .level()
        .getBiome(player.blockPosition())
        .unwrapKey()
        .map(biome -> BiomeIcons.of(biome.identifier().toString()))
        .orElse("");
  }

  /**
   * Saves a spot in "My places", unless that block is there already.
   *
   * @param reply hears how it went, but for a failed save: {@link NotebookStore} tells that one
   * @return whether it was saved
   */
  boolean save(Minecraft minecraft, Spot spot, Consumer<Component> reply) {
    store.open(minecraft);
    if (!store.editable()) {
      reply.accept(Component.translatable("notebook.share.read_only"));
      return false;
    }
    Notebook notebook = store.notebook();
    List<Place> places = notebook.places();
    Place saved = spot.savedIn(places);
    if (saved != null) {
      reply.accept(Component.translatable("notebook.quick.already", saved.name()));
      return false;
    }
    if (!notebook.canAddPlace()) {
      reply.accept(Component.translatable("notebook.share.full"));
      return false;
    }
    Place place = spot.toPlace(places);
    store.update(notebook.withPlaceAdded(place));
    if (!store.saveIfDirty(minecraft)) {
      return false;
    }
    reply.accept(
        Component.translatable(
            "notebook.quick.saved", place.name(), place.x() + ", " + place.y() + ", " + place.z()));
    return true;
  }
}
