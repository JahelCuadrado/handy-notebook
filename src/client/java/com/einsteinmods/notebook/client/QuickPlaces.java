package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.Spot;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Saves where the player is, or was, in "My places" without opening the notebook: with a key (none
 * until the player chooses it) or from a screenshot's chat line ({@link ScreenshotLine}). The place
 * is named after its biome; its name can be changed in the notebook.
 *
 * <p>Cost: per client tick, one click counter and one flag read; per place saved, one biome lookup,
 * one look through the places and one save of the notebook. Client thread only.
 */
final class QuickPlaces {
  /** Its name in Controls and in {@code options.txt}. */
  static final String KEY = "key.handynotebook.save_place";

  private final NotebookStore store;
  private final KeyMapping key;

  /** Whether the key has been down since the last press: holding it repeats the click. */
  private boolean held;

  QuickPlaces(NotebookStore store) {
    this.store = store;
    this.key =
        KeyMappingHelper.registerKeyMapping(
            new KeyMapping(
                KEY,
                InputConstants.UNKNOWN.getValue(),
                KeyMapping.Category.register(
                    Identifier.fromNamespaceAndPath(NotebookClient.MOD_ID, "main"))));
  }

  /** {@code ClientTickEvents.END_CLIENT_TICK}. */
  void tick(Minecraft minecraft) {
    boolean clicked = false;
    while (key.consumeClick()) {
      clicked = true;
    }
    if (clicked && !held) {
      LocalPlayer player = minecraft.player;
      Spot spot = here(minecraft);
      if (player != null && spot != null) {
        save(minecraft, spot, player::sendOverlayMessage);
      }
    }
    held = key.isDown();
  }

  /** Where the player stands now, or null without a world. */
  static @Nullable Spot here(Minecraft minecraft) {
    LocalPlayer player = minecraft.player;
    if (player == null) {
      return null;
    }
    BlockPos position = player.blockPosition();
    String dimension = player.level().dimension().identifier().toString();
    return new Spot(
        position.getX(), position.getY(), position.getZ(), dimension, name(player, dimension));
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
