package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.LiveIds;
import com.einsteinmods.notebook.core.LiveMessages;
import com.einsteinmods.notebook.core.LiveRefusal;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.network.LiveRequestPayload;
import com.einsteinmods.notebook.network.LiveUpdatePayload;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The live boards of a running server (or of the open singleplayer world): joins {@link LiveHub} to
 * its players, its network and its save. Made when the server has started, server thread only.
 *
 * <p>They are saved with the world ({@link #worldSaved}) and only after a change, in a file of
 * their own ({@link LiveBoardsFile}). One that does not read is first copied aside ({@code
 * live_boards.dat.bad-<time>}); if even that fails, or a later version of the mod wrote it, there
 * are no live boards until the next start and the file is not touched.
 *
 * <p>Cost: nothing per tick. Starting reads one file and saving writes it on vanilla's IO threads;
 * the rest is {@link LiveHub}'s. Pictures of albums are files of their own ({@link PhotoFolder}),
 * written once and read, on the IO threads, when someone asks for one.
 */
public final class LiveBoards implements LiveHub.Link, LiveHub.Vault {
  private static final Logger LOGGER = LogUtils.getLogger();
  private static final byte[] NO_CONTENT = new byte[0];
  private static final String NOBODY = "";

  /** How players are found and reached: Fabric's networking in the game, a recorder in tests. */
  public interface Network {
    /** The player with this id if they are online and have Notebook, or null. */
    @Nullable ServerPlayer player(UUID id);

    void send(ServerPlayer player, LiveUpdatePayload payload);
  }

  private final MinecraftServer server;
  private final Network network;
  private final Path file;
  private final PhotoFolder photos;

  /** Pictures to delete after the next write: until then the save on disk still names them. */
  private final ConcurrentLinkedQueue<Path> droppedPhotos = new ConcurrentLinkedQueue<>();

  private volatile @Nullable LiveHub hub;

  /** Something changed since the last write (or that write failed, told by an IO thread). */
  private volatile boolean dirty;

  /** The last write asked for: the next one waits for it. */
  private CompletableFuture<Boolean> lastWrite = CompletableFuture.completedFuture(true);

  private LiveBoards(MinecraftServer server, Path dataFolder, Network network) {
    this.server = server;
    this.network = network;
    this.file = dataFolder.resolve(LiveBoardsFile.PATH);
    this.photos = PhotoFolder.in(dataFolder);
  }

  /**
   * Reads the world's live boards.
   *
   * @param clock a monotonic clock in milliseconds
   */
  public static LiveBoards open(MinecraftServer server, Network network, LongSupplier clock) {
    return open(server, server.getWorldPath(LevelResource.DATA), network, clock);
  }

  /** {@link #open} on another folder, so tests can have their own. */
  public static LiveBoards open(
      MinecraftServer server, Path dataFolder, Network network, LongSupplier clock) {
    LiveBoards boards = new LiveBoards(server, dataFolder, network);
    boards.load(clock);
    return boards;
  }

  /** The file the boards are saved in. */
  public Path file() {
    return file;
  }

  private void load(LongSupplier clock) {
    LiveHub.Saved saved = LiveHub.Saved.NOTHING;
    if (Files.exists(file)) {
      try {
        LiveBoardsFile.Read read = LiveBoardsFile.read(file);
        if (read.newer()) {
          LOGGER.error("Live boards {} were saved by a newer Notebook: not shared", file);
          return;
        }
        saved = read.saved();
      } catch (IOException damaged) {
        try {
          Path bad = NotebookFile.copyAside(file, Instant.now());
          LOGGER.error("Damaged live boards {} were set aside as {}", file, bad, damaged);
        } catch (IOException exception) {
          LOGGER.error("Could not set damaged live boards {} aside: not shared", file, exception);
          return;
        }
        dirty = true;
      }
    }
    LiveHub made = new LiveHub(saved, this, this, clock);
    if (made.unreadableBoards() > 0) {
      LOGGER.error("{} live boards in {} do not read; kept as is", made.unreadableBoards(), file);
    }
    hub = made;
  }

  /**
   * {@code ServerLifecycleEvents.AFTER_SAVE}: the world was saved, so the boards are too if they
   * changed.
   *
   * @param flush wait until it is on disk (the server is stopping, or {@code /save-all flush})
   */
  public void worldSaved(boolean flush) {
    LiveHub open = hub;
    if (open != null && dirty) {
      write(open);
    }
    if (flush) {
      lastWrite.join();
    }
  }

  /** Writes what the hub has now, after any earlier write; false when it could not. */
  private CompletableFuture<Boolean> write(LiveHub from) {
    LiveHub.Saved saved = from.save();
    dirty = false;
    List<Path> dropped = new ArrayList<>();
    for (Path photo = droppedPhotos.poll(); photo != null; photo = droppedPhotos.poll()) {
      dropped.add(photo);
    }
    lastWrite = lastWrite.thenApplyAsync(ignored -> writeFile(saved, dropped), Util.ioPool());
    return lastWrite;
  }

  private boolean writeFile(LiveHub.Saved saved, List<Path> dropped) {
    try {
      LiveBoardsFile.write(file, saved);
      photos.delete(dropped);
      return true;
    } catch (IOException exception) {
      LOGGER.error("Could not save live boards {}", file, exception);
      droppedPhotos.addAll(dropped);
      dirty = true;
      return false;
    }
  }

  /** A client's request ({@code ServerPlayNetworking} handler). */
  public void handle(ServerPlayer from, LiveRequestPayload payload) {
    LiveHub open = hub;
    if (open != null) {
      open.handle(
          new LiveHub.Person(from.getUUID(), from.getGameProfile().name()),
          payload.message(),
          payload.content());
      return;
    }
    // No boards to keep here: only a board waiting to become a live one needs an answer.
    if (LiveMessages.readRequest(payload.message()).orElse(null)
        instanceof LiveRequest.Create create) {
      byte[] message =
          LiveMessages.write(
              new LiveUpdate.Refused(
                  LiveIds.NONE, create.number(), LiveRefusal.UNAVAILABLE, NOBODY));
      network.send(from, new LiveUpdatePayload(message, NO_CONTENT));
    }
  }

  /** A player left (server thread). */
  public void disconnected(UUID player) {
    LiveHub open = hub;
    if (open != null) {
      open.disconnected(player);
    }
  }

  /**
   * Runs {@code task} on the server thread, and not at all once the server has stopped: {@code
   * MinecraftServer#execute} would then run it on the calling thread.
   */
  private void onServer(Runnable task) {
    server.execute(
        () -> {
          if (server.isSameThread()) {
            task.run();
          }
        });
  }

  @Override
  public @Nullable String onlineName(UUID player) {
    ServerPlayer online = network.player(player);
    return online == null ? null : online.getGameProfile().name();
  }

  @Override
  public void send(UUID player, byte[] message, byte[] content) {
    ServerPlayer online = network.player(player);
    LiveUpdatePayload payload = new LiveUpdatePayload(message, content);
    if (online == null) {
      return;
    }
    if (payload.fits()) {
      network.send(online, payload);
    } else {
      LOGGER.error("Live board message too big ({} + {})", message.length, content.length);
    }
  }

  @Override
  public void changed() {
    dirty = true;
  }

  @Override
  public void store(byte[] board, Consumer<Boolean> done) {
    LiveHub open = hub;
    if (open == null) {
      done.accept(false);
      return;
    }
    write(open)
        .thenApply(written -> written && onDisk(board))
        .thenAccept(stored -> onServer(() -> done.accept(stored)));
  }

  @Override
  public void storePhoto(String album, String photo, byte[] jpeg, Consumer<Boolean> done) {
    Util.ioPool()
        .execute(
            () -> {
              boolean stored = photos.write(album, photo, jpeg);
              onServer(() -> done.accept(stored));
            });
  }

  @Override
  public void readPhoto(String album, String photo, Consumer<byte[]> done) {
    Util.ioPool()
        .execute(
            () -> {
              byte[] jpeg = photos.read(album, photo);
              onServer(() -> done.accept(jpeg));
            });
  }

  @Override
  public void dropPhotos(String album, List<String> dropped) {
    for (String photo : dropped) {
      droppedPhotos.add(photos.file(album, photo));
      dirty = true;
    }
  }

  /** The file read back: its owner deletes their own copy on this answer. */
  private boolean onDisk(byte[] board) {
    try {
      for (byte[] each : LiveBoardsFile.read(file).saved().boards()) {
        if (Arrays.equals(each, board)) {
          return true;
        }
      }
    } catch (IOException exception) {
      LOGGER.error("Could not read live boards {} back", file, exception);
    }
    return false;
  }
}
