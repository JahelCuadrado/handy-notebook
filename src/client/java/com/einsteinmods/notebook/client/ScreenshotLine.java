package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.PhotoFiles.Photo;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.Nullable;

/**
 * The chat line after each screenshot: see it, save the place it was taken from, and add it to a
 * shared album ({@link AlbumClient}). The first two need nothing from the server.
 *
 * <p>Cost: nothing per tick or frame; per screenshot, a biome lookup, one chat line and the
 * question of which structure it is. Client thread only, but the wrapped callback of {@link
 * #tellToo}.
 */
final class ScreenshotLine {
  private static final String VIEW_COMMAND = "/handynotebook view ";
  private static final String PLACE_COMMAND = "/handynotebook place ";

  /** Vanilla's line for a screenshot ({@code Screenshot#grab}): its argument opens the file. */
  private static final String SAVED_KEY = "screenshot.success";

  /** Screenshots whose buttons work at once; the oldest are forgotten. */
  private static final int MAX_SHOTS = 100;

  /**
   * @param sighting where the player was when taking it, not when clicking
   */
  private record Shot(int number, Photo photo, QuickPlaces.Sighting sighting) {}

  private final LiveClient live;
  private final QuickPlaces places;
  private final Photos photos;
  private final SettingsStore settings;
  private final List<Shot> shots = new ArrayList<>();

  ScreenshotLine(LiveClient live, QuickPlaces places, Photos photos, SettingsStore settings) {
    this.live = live;
    this.places = places;
    this.photos = photos;
    this.settings = settings;
  }

  /** {@code ClientPlayConnectionEvents.JOIN}: a spot of another world is not saved in this one. */
  void joined() {
    shots.clear();
  }

  /**
   * A screenshot is being taken: where the player is now goes with it.
   *
   * @param vanilla hears how it went, on the thread that writes the file
   * @return what tells {@code vanilla} and then the player
   */
  Consumer<Component> tellToo(Minecraft minecraft, Consumer<Component> vanilla) {
    QuickPlaces.Sighting sighting = places.look(minecraft);
    if (sighting == null) {
      return vanilla; // The key works on the title screen too.
    }
    return message -> {
      vanilla.accept(message);
      Path file = savedFile(message);
      if (file != null) {
        Photo photo = new Photo(file, LocalDateTime.now());
        minecraft.execute(() -> saved(minecraft, photo, sighting));
      }
    };
  }

  private static @Nullable Path savedFile(Component message) {
    return message.getContents() instanceof TranslatableContents contents
            && contents.getKey().equals(SAVED_KEY)
            && contents.getArgs().length > 0
            && contents.getArgs()[0] instanceof Component name
            && name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile saved
        ? saved.file().toPath()
        : null;
  }

  private void saved(Minecraft minecraft, Photo photo, QuickPlaces.Sighting sighting) {
    if (minecraft.player == null) {
      return; // Left the world meanwhile.
    }
    if (shots.size() == MAX_SHOTS) {
      shots.removeFirst();
    }
    int number = live.takeNumber();
    shots.add(new Shot(number, photo, sighting));
    MutableComponent line =
        Component.empty()
            .append(button("notebook.quick.view", VIEW_COMMAND + number))
            .append(" ")
            .append(button("notebook.quick.place", PLACE_COMMAND + number));
    Component albums = live.albums().taken(minecraft, photo);
    if (albums != null) {
      line.append(" · ").append(albums);
    }
    LiveClient.log(minecraft, line);
  }

  private static Component button(String key, String command) {
    return Component.literal("[")
        .append(Component.translatable(key))
        .append("]")
        .withStyle(
            style ->
                style
                    .withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent.RunCommand(command))
                    .withHoverEvent(
                        new HoverEvent.ShowText(Component.translatable(key + ".hover"))));
  }

  /** A chat button ran {@code /handynotebook view <number>}; closing it goes back to the game. */
  boolean view(Minecraft minecraft, int number, Consumer<Component> reply) {
    Shot shot = shot(number, reply);
    if (shot == null) {
      return false;
    }
    settings.load(minecraft);
    // Later: whoever ran the command sets the screen that follows it.
    minecraft.schedule(
        () ->
            minecraft.gui.setScreen(
                new PhotoScreen(null, live, photos, List.of(new Picture.Own(shot.photo())), 0)));
    return true;
  }

  /** A chat button ran {@code /handynotebook place <number>}. */
  boolean savePlace(Minecraft minecraft, int number, Consumer<Component> reply) {
    Shot shot = shot(number, reply);
    return shot != null && places.save(minecraft, shot.sighting().spot(), reply);
  }

  private @Nullable Shot shot(int number, Consumer<Component> reply) {
    for (Shot shot : shots) {
      if (shot.number() == number) {
        return shot;
      }
    }
    reply.accept(Component.translatable("notebook.quick.unknown"));
    return null;
  }

  /** The number of the last screenshot's buttons, or 0. */
  int lastShot() {
    return shots.isEmpty() ? 0 : shots.getLast().number();
  }
}
