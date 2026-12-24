package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.PhotoFiles.Photo;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * This player's end of the shared albums' pictures: the part of a new screenshot's chat line that
 * offers it to them ({@link ScreenshotLine}), sending one, and asking for the ones shown. A
 * screenshot only ever leaves this computer when its player clicks an album's name, or has made
 * that album automatic. The albums themselves are live boards: {@link LiveClient}.
 *
 * <p>Client thread only. Cost: nothing per tick or frame; per screenshot, a look at the list of
 * albums; per picture sent, reading and shrinking it on a worker thread.
 */
final class AlbumClient {
  private static final Logger LOGGER = LogUtils.getLogger();
  private static final byte[] NOTHING = new byte[0];
  private static final String ADD_COMMAND = "/handynotebook photo ";

  /** Albums offered in one line; the others are in the notebook. */
  private static final int MAX_BUTTONS = 5;

  /** Chat buttons that work at once; the oldest are forgotten. */
  private static final int MAX_OFFERS = 100;

  /** A chat button: this screenshot to that album. */
  private record Offer(int number, Photo photo, String album) {}

  private final LiveClient live;
  private final SettingsStore settings;
  private final List<Offer> offers = new ArrayList<>();

  /** Who waits for each picture asked for, by its id. */
  private final Map<String, List<Consumer<byte[]>>> asked = new HashMap<>();

  /** Goes up with each connection: a picture made ready for an earlier one is not sent. */
  private int connection;

  AlbumClient(LiveClient live, SettingsStore settings) {
    this.live = live;
    this.settings = settings;
  }

  void joined() {
    connection++;
    offers.clear();
    forgetAsked();
  }

  /** The albums this player may add to. */
  List<LiveUpdate.Entry> open() {
    return live.entries().stream()
        .filter(entry -> entry.kind() == LiveKind.PHOTOS && entry.role().canEdit())
        .toList();
  }

  /** Whether this player's new screenshots go to an album without asking. */
  boolean auto(Minecraft minecraft, String album) {
    settings.load(minecraft);
    return settings.autoAlbum(album);
  }

  void setAuto(Minecraft minecraft, String album, boolean auto) {
    settings.load(minecraft);
    settings.setAutoAlbum(album, auto);
  }

  // ---------------------------------------------------------------------------------------------
  // Adding.

  /**
   * A new screenshot: to the automatic albums at once.
   *
   * @return the part of the chat line that offers it to the others, or null without any
   */
  @Nullable Component taken(Minecraft minecraft, Photo photo) {
    List<LiveUpdate.Entry> albums = open();
    if (albums.isEmpty() || !LiveClient.available()) {
      return null;
    }
    List<LiveUpdate.Entry> asking = new ArrayList<>();
    for (LiveUpdate.Entry album : albums) {
      if (auto(minecraft, album.board())) {
        add(minecraft, album.board(), photo);
      } else {
        asking.add(album);
      }
    }
    return asking.isEmpty() ? null : offer(asking, photo);
  }

  private Component offer(List<LiveUpdate.Entry> albums, Photo photo) {
    MutableComponent buttons = Component.empty();
    for (LiveUpdate.Entry album : albums.subList(0, Math.min(MAX_BUTTONS, albums.size()))) {
      int number = live.takeNumber();
      if (offers.size() == MAX_OFFERS) {
        offers.removeFirst();
      }
      offers.add(new Offer(number, photo, album.board()));
      buttons.append(" ").append(button(album.title(), number));
    }
    return Component.translatable("notebook.album.offer", buttons);
  }

  private static Component button(String album, int number) {
    return Component.literal("[" + album + "]")
        .withStyle(
            style ->
                style
                    .withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent.RunCommand(ADD_COMMAND + number))
                    .withHoverEvent(
                        new HoverEvent.ShowText(
                            Component.translatable("notebook.album.offer.hover", album))));
  }

  /** A chat button ran {@code /handynotebook photo <number>}. */
  boolean addOffered(Minecraft minecraft, int number, Consumer<Component> reply) {
    for (Offer offer : offers) {
      if (offer.number() == number) {
        offers.remove(offer); // Once: a second click does not add it twice.
        add(minecraft, offer.album(), offer.photo());
        return true;
      }
    }
    reply.accept(Component.translatable("notebook.album.offer_unknown"));
    return false;
  }

  /** The number of the last chat button made and not clicked, or 0. */
  int lastOffer() {
    return offers.isEmpty() ? 0 : offers.getLast().number();
  }

  /** Shrinks a screenshot and sends it; the server's answer, or a failure, is told. */
  void add(Minecraft minecraft, String album, Photo photo) {
    long taken = photo.taken().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    int now = connection;
    Util.backgroundExecutor()
        .execute(
            () -> {
              byte[] jpeg = readyOrNull(photo.file());
              minecraft.execute(
                  () -> {
                    if (now == connection) {
                      send(minecraft, album, jpeg, taken);
                    }
                  });
            });
  }

  private static byte @Nullable [] readyOrNull(Path file) {
    try {
      return Jpegs.fromScreenshot(file);
    } catch (IOException | RuntimeException exception) {
      LOGGER.warn("Could not make {} ready for an album", file, exception);
      return null;
    }
  }

  private void send(Minecraft minecraft, String album, byte @Nullable [] jpeg, long taken) {
    if (jpeg == null
        || !live.send(new LiveRequest.AddPhoto(album, live.takeNumber(), taken), jpeg)) {
      LiveClient.tell(minecraft, Component.translatable("notebook.album.add_failed"), true);
    }
  }

  void added(Minecraft minecraft, LiveUpdate.PhotoAdded added) {
    if (added.number() != 0) {
      LiveClient.tell(
          minecraft, Component.translatable("notebook.album.added", added.title()), true);
    } else if (!minecraft.isBlocked(added.whoId())) {
      LiveClient.tell(
          minecraft,
          Component.translatable("notebook.album.added_by", added.who(), added.title()),
          true);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Showing.

  /**
   * Asks the server for a picture.
   *
   * @param then hears its JPEG, or nothing (empty) when it cannot be had; always called once
   */
  void fetch(String album, String photo, Consumer<byte[]> then) {
    List<Consumer<byte[]>> waiting = asked.computeIfAbsent(photo, id -> new ArrayList<>());
    waiting.add(then);
    if (waiting.size() == 1 && !live.send(new LiveRequest.GetPhoto(album, photo), NOTHING)) {
      received(photo, NOTHING);
    }
  }

  void received(String photo, byte[] jpeg) {
    List<Consumer<byte[]>> waiting = asked.remove(photo);
    if (waiting != null) {
      waiting.forEach(then -> then.accept(jpeg));
    }
  }

  /** Nobody waits any more: the notebook was closed, or this is another server. */
  void forgetAsked() {
    for (String photo : List.copyOf(asked.keySet())) {
      received(photo, NOTHING);
    }
  }
}
