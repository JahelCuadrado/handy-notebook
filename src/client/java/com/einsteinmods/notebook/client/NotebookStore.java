package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.NotebookFormatException;
import com.einsteinmods.notebook.core.NotebookJson;
import com.einsteinmods.notebook.core.OwnNotebookStatus;
import com.einsteinmods.notebook.core.Pin;
import com.einsteinmods.notebook.core.Pinned;
import com.einsteinmods.notebook.core.SaveQueue;
import com.einsteinmods.notebook.core.StoragePaths;
import com.einsteinmods.notebook.network.OwnNotebookAnswerPayload;
import com.einsteinmods.notebook.network.OwnNotebookPayload;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * This player's own notebook in the world or server they are in: loaded on joining (what is pinned
 * shows at once) or when the notebook opens, kept in memory while connected, saved when it changes.
 * Calls happen on the client thread, except {@link #worldStarted}/{@link #worldStopped} (integrated
 * server thread), which only swap volatile paths, and {@link #disconnected}, which Fabric may call
 * on the network thread: what loads, changes or saves the notebook is {@code synchronized}, so two
 * threads never write the file at once. It must not be handed to the client thread instead: {@code
 * Minecraft#disconnect} drops queued tasks, and the save with them.
 *
 * <p>Where it is kept:
 *
 * <ul>
 *   <li>Whoever has the world open (singleplayer or a LAN host): their file in the world's folder
 *       ({@link StoragePaths#playerFile}), written on leaving the notebook and on disconnect.
 *   <li>A guest of a world or server with Notebook: that same file, which the server reads and
 *       writes for them ({@link OwnNotebookPayload}). Each change is sent at once, one save at a
 *       time ({@link SaveQueue}), as nothing can be sent once the connection is lost; what the
 *       server never confirmed is then left in {@link StoragePaths#UNSENT_FOLDER}.
 *   <li>A server without Notebook: one file per address in {@code <game dir>/notebook/servers},
 *       named by {@link StoragePaths#serverFileName} (a LAN game by its host only). It moves to the
 *       server the first time that has Notebook and nothing of this player's. Realms are named by
 *       the address the client got for them: 26.3 gives the client no realm id ({@code
 *       RealmsServer#toServerData} keeps only the realm's name, which its owner can change, and its
 *       address).
 * </ul>
 *
 * <p>A notebook that cannot be saved safely is read-only ({@link #editable} false, with a notice):
 * not here yet, no address to name it, an unreadable file, or a file from a later version. A failed
 * save shows a toast and keeps the changes in memory to try again; they are only dropped (with
 * another toast) if a different notebook is opened and the retry fails too.
 */
final class NotebookStore {
  private static final Component PINS_FULL = Component.translatable("notebook.pin.full", Pin.MAX);
  private static final Logger LOGGER = LogUtils.getLogger();
  private static final SystemToast.SystemToastId SAVE_FAILED = new SystemToast.SystemToastId();
  private static final byte[] NO_CONTENT = new byte[0];
  private static final int NONE_ASKED = 0;
  private static final String MOVED_SUFFIX = ".moved-";
  private static final String JSON = ".json";

  /**
   * The open world's folder and its {@code data} folder, captured on the integrated server's thread
   * when it starts: {@code MinecraftServer#getWorldPath} fills a plain {@code HashMap} in {@code
   * LevelStorageSource.LevelStorageAccess#getLevelPath}, unsafe to call from the client thread.
   */
  private volatile @Nullable Path worldFolder;

  private volatile @Nullable Path dataFolder;

  private @Nullable Path file;

  /** Whether the server keeps this notebook; then {@link #file} is null. */
  private boolean remote;

  /** The request for the notebook not answered yet, or {@link #NONE_ASKED}. */
  private int asked = NONE_ASKED;

  private int nextNumber = NONE_ASKED + 1;
  private SaveQueue queue = new SaveQueue();

  /** Why a save failed, for the next screen: it was found out on the network thread. */
  private volatile @Nullable Component untold;

  /** The file on this computer the notebook comes from, until the server has it. */
  private @Nullable Path movingFrom;

  private Notebook notebook = Notebook.EMPTY;
  private boolean dirty;
  private boolean editable;
  private int selectedBoard;
  private int selectedNoteBoard;
  private @Nullable Component notice;

  /** {@code ServerLifecycleEvents.SERVER_STARTED}: an integrated server opened a world. */
  void worldStarted(MinecraftServer server) {
    dataFolder = server.getWorldPath(LevelResource.DATA).normalize();
    worldFolder = server.getWorldPath(LevelResource.ROOT).normalize();
  }

  /** {@code ServerLifecycleEvents.SERVER_STOPPED}. */
  void worldStopped(MinecraftServer server) {
    worldFolder = null;
    dataFolder = null;
  }

  /**
   * Loads the notebook of where the player is now, unless it is already the one in memory (then
   * unsaved changes stay). Called when the notebook opens.
   */
  synchronized void open(Minecraft minecraft) {
    if (keptByServer(minecraft)) {
      if (!remote) {
        ask(minecraft);
      }
      return;
    }
    Path target = fileFor(minecraft);
    if (target != null && target.equals(file)) {
      return;
    }
    leave(minecraft);
    file = target;
    if (target == null) {
      notice =
          Component.translatable(
              minecraft.getSingleplayerServer() == null
                  ? "notebook.notice.no_address"
                  : "notebook.notice.unreadable");
      return;
    }
    loadFile(target);
  }

  /** Whether the player is a guest of a world or server that keeps their notebook. */
  private static boolean keptByServer(Minecraft minecraft) {
    return minecraft.getSingleplayerServer() == null
        && ClientPlayNetworking.canSend(OwnNotebookPayload.TYPE);
  }

  /** Saves the notebook in memory, if it can be, and forgets it. */
  private void leave(Minecraft minecraft) {
    if (remote) {
      keepUnsent(minecraft);
    } else if (!saveIfDirty(minecraft)) {
      LOGGER.error("Dropping unsaved notebook changes for {}", file);
    }
    forget();
    selectedBoard = 0;
    selectedNoteBoard = 0;
  }

  private void forget() {
    file = null;
    remote = false;
    asked = NONE_ASKED;
    queue = new SaveQueue();
    movingFrom = null;
    notebook = Notebook.EMPTY;
    dirty = false;
    editable = false;
    notice = null;
  }

  private void loadFile(Path target) {
    try {
      NotebookFile.Loaded loaded = NotebookFile.load(target, Instant.now());
      notebook = loaded.notebook();
      switch (loaded.status()) {
        case OK -> editable = true;
        case RECOVERED -> {
          editable = true;
          Path bad = Objects.requireNonNull(loaded.badCopy());
          LOGGER.warn("Damaged notebook {} was set aside as {}", target, bad);
          notice =
              Component.translatable(
                  "notebook.notice.recovered", Objects.toString(bad.getFileName()));
        }
        case NEWER -> notice = Component.translatable("notebook.notice.newer");
      }
    } catch (IOException exception) {
      LOGGER.error("Could not read notebook {}; it will not be saved over", target, exception);
      notice = Component.translatable("notebook.notice.unreadable");
    }
  }

  Notebook notebook() {
    return notebook;
  }

  /** Where one more thing pinned to the game screen goes, or null (and says so) with no room. */
  @Nullable Pin newPin() {
    List<Pin> pins = notebook.pinned().stream().map(Pinned::pin).toList();
    if (pins.size() >= Pin.MAX) {
      LiveClient.tell(Minecraft.getInstance(), PINS_FULL, false);
      return null;
    }
    return Pin.next(pins);
  }

  /** The pin something gets when its pin icon is clicked: none if it had one. */
  @Nullable Pin toggled(@Nullable Pin pin) {
    return pin == null ? newPin() : null;
  }

  /** False when changes could not be kept: the notebook is shown read-only. */
  boolean editable() {
    return editable;
  }

  /** A warning to show in the screen (damaged, unreadable or newer file, no address), or null. */
  @Nullable Component notice() {
    return notice;
  }

  /** The board last shown, kept while connected (not saved). */
  int selectedBoard() {
    return selectedBoard;
  }

  void selectBoard(int board) {
    selectedBoard = board;
  }

  /** The corkboard last shown, kept while connected (not saved). */
  int selectedNoteBoard() {
    return Math.clamp(selectedNoteBoard, 0, notebook.noteBoards().size() - 1);
  }

  void selectNoteBoard(int board) {
    selectedNoteBoard = board;
  }

  /** Replaces the notebook; ignored while it is read-only. */
  synchronized void update(Notebook next) {
    if (!editable) {
      return;
    }
    notebook = next;
    if (remote) {
      queue.changed();
      sendIfDue(Minecraft.getInstance());
    } else {
      dirty = true;
    }
  }

  /**
   * Writes the notebook if it changed since the last save (player left the notebook, disconnect).
   *
   * @return false when the write failed (a toast told the player; the changes stay in memory). What
   *     the server keeps is only known later: {@link #saveThen}
   */
  synchronized boolean saveIfDirty(Minecraft minecraft) {
    if (remote) {
      return sendIfDue(minecraft);
    }
    Path target = file;
    if (!dirty || !editable || target == null) {
      return true;
    }
    try {
      NotebookFile.save(target, notebook);
      dirty = false;
      return true;
    } catch (IOException exception) {
      LOGGER.error("Could not save notebook {}", target, exception);
      tellNotSaved(minecraft, Component.translatable("notebook.toast.save_failed.detail"));
      return false;
    }
  }

  /**
   * Saves the notebook and tells {@code done}, once, whether it is on disk: at once for a file of
   * this computer, on the server's answer when it keeps the notebook. If the connection is lost
   * first, {@code done} is never called.
   */
  synchronized void saveThen(Minecraft minecraft, Consumer<Boolean> done) {
    if (!remote) {
      done.accept(saveIfDirty(minecraft));
      return;
    }
    queue.whenStored(done);
    if (!sendIfDue(minecraft)) {
      queue.failed();
    }
  }

  /**
   * Shows the toast now or, from the network thread ({@link #disconnected}), with the next screen:
   * laying its text out there throws, as it may upload glyphs, and {@code Minecraft#disconnect}
   * drops queued tasks.
   */
  private void tellNotSaved(Minecraft minecraft, Component detail) {
    if (!minecraft.isSameThread()) {
      untold = detail;
      return;
    }
    SystemToast.addOrUpdate(
        minecraft.gui.toastManager(),
        SAVE_FAILED,
        Component.translatable("notebook.toast.save_failed"),
        detail);
  }

  /** {@code ScreenEvents.AFTER_INIT}: shows what the network thread could not. */
  void screenOpened(Minecraft minecraft) {
    Component detail = untold;
    if (detail != null) {
      untold = null;
      tellNotSaved(minecraft, detail);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Kept by the server.

  /**
   * {@code ClientPlayConnectionEvents.JOIN}: a guest asks for their notebook, so it is here before
   * they open it; anyone else's file is read. Also after the server reconfigured the connection,
   * which leaves without a disconnect.
   */
  synchronized void joined(Minecraft minecraft) {
    if (remote) {
      leave(minecraft);
    }
    if (keptByServer(minecraft)) {
      ask(minecraft);
    } else {
      open(minecraft);
    }
  }

  private void ask(Minecraft minecraft) {
    leave(minecraft);
    remote = true;
    notice = Component.translatable("notebook.notice.loading");
    asked = nextNumber++;
    ClientPlayNetworking.send(new OwnNotebookPayload(asked, false, NO_CONTENT));
  }

  /**
   * The server answered.
   *
   * @return whether the notebook just came, so an open screen must show it
   */
  synchronized boolean answered(Minecraft minecraft, OwnNotebookAnswerPayload answer) {
    if (!remote) {
      return false;
    }
    if (asked == NONE_ASKED) {
      saveAnswered(minecraft, answer);
      return false;
    }
    if (answer.number() != asked) {
      return false;
    }
    asked = NONE_ASKED;
    notice = null;
    came(minecraft, answer);
    return true;
  }

  private void came(Minecraft minecraft, OwnNotebookAnswerPayload answer) {
    switch (answer.status()) {
      case FOUND -> {
        try {
          NotebookJson.Parsed parsed =
              NotebookJson.parse(new String(answer.content(), StandardCharsets.UTF_8));
          notebook = parsed.notebook();
          editable = !parsed.newer();
          notice = parsed.newer() ? Component.translatable("notebook.notice.newer") : null;
        } catch (NotebookFormatException unreadable) {
          LOGGER.error("The server sent a notebook that does not read", unreadable);
          notice = Component.translatable("notebook.notice.unreadable");
        }
      }
      case NONE -> moveToServer(minecraft);
      case RECOVERED -> {
        editable = true;
        notice = Component.translatable("notebook.notice.recovered_by_server");
      }
      default -> notice = Component.translatable("notebook.notice.unreadable");
    }
  }

  /** The server has nothing of this player's: what they wrote here without it goes there. */
  private void moveToServer(Minecraft minecraft) {
    Path local = serverFile(minecraft);
    if (local == null || !Files.exists(local)) {
      editable = true;
      return;
    }
    loadFile(local);
    if (editable && !notebook.equals(Notebook.EMPTY)) {
      movingFrom = local;
      queue.changed();
      sendIfDue(minecraft);
    }
  }

  private void saveAnswered(Minecraft minecraft, OwnNotebookAnswerPayload answer) {
    boolean stored = answer.status() == OwnNotebookStatus.STORED;
    if (!queue.answered(answer.number(), stored)) {
      return;
    }
    if (!stored) {
      tellNotSaved(minecraft, Component.translatable("notebook.toast.save_failed.server"));
      return;
    }
    Path moved = movingFrom;
    if (moved != null) {
      movingFrom = null;
      setAside(moved);
    }
    sendIfDue(minecraft);
  }

  /** So another world at the same address does not get this notebook too. */
  private static void setAside(Path moved) {
    try {
      Files.move(
          moved,
          moved.resolveSibling(
              moved.getFileName() + MOVED_SUFFIX + NotebookFile.timestamp(Instant.now())));
    } catch (IOException exception) {
      LOGGER.error("Could not set {} aside, now kept by the server", moved, exception);
    }
  }

  /**
   * Sends the notebook if it changed and no other save is on its way.
   *
   * @return false when it is too big for the server (a toast told the player)
   */
  private boolean sendIfDue(Minecraft minecraft) {
    if (!queue.due()) {
      return true;
    }
    OwnNotebookPayload payload =
        new OwnNotebookPayload(
            nextNumber++,
            true,
            NotebookJson.writeCompact(notebook).getBytes(StandardCharsets.UTF_8));
    if (!payload.fits()) {
      tellNotSaved(minecraft, Component.translatable("notebook.toast.save_failed.too_big"));
      return false;
    }
    queue.sending(payload.number());
    ClientPlayNetworking.send(payload);
    return true;
  }

  /** The connection is gone and the server did not confirm the last changes: a copy stays here. */
  private void keepUnsent(Minecraft minecraft) {
    if (!queue.unsaved()) {
      return;
    }
    String name = NotebookFile.timestamp(Instant.now()) + JSON;
    Path copy = minecraft.gameDirectory.toPath().resolve(StoragePaths.UNSENT_FOLDER).resolve(name);
    try {
      NotebookFile.save(copy, notebook);
      LOGGER.warn("The server did not confirm the last notebook changes: kept in {}", copy);
      tellNotSaved(minecraft, Component.translatable("notebook.toast.save_failed.kept", name));
    } catch (IOException exception) {
      LOGGER.error("Could not keep the notebook changes the server did not get", exception);
    }
  }

  /**
   * {@code ClientPlayConnectionEvents.DISCONNECT}: save, then forget this world's notebook. If the
   * save fails it stays in memory (the toast says so) and is tried again when the notebook opens.
   */
  synchronized void disconnected(Minecraft minecraft) {
    if (remote) {
      keepUnsent(minecraft);
    } else if (!saveIfDirty(minecraft)) {
      return;
    }
    forget();
  }

  /** The current world's or server's notebook file; null when it cannot be named. */
  private @Nullable Path fileFor(Minecraft minecraft) {
    if (minecraft.getSingleplayerServer() != null) {
      Path world = worldFolder;
      Path data = dataFolder;
      LocalPlayer player = minecraft.player;
      if (world == null || data == null || player == null) {
        return null;
      }
      Path own = StoragePaths.playerFile(data, player.getUUID());
      return claimOld(world.resolve(StoragePaths.OLD_WORLD_FILE_NAME), own) ? own : null;
    }
    return serverFile(minecraft);
  }

  /**
   * A world's notebook from before there was one per player becomes that of whoever opens it first.
   *
   * @return false when it could not be moved (opening an empty one would hide it)
   */
  private static boolean claimOld(Path old, Path own) {
    if (!Files.exists(old) || Files.exists(own)) {
      return true;
    }
    try {
      Files.createDirectories(own.getParent());
      Files.move(old, own);
      return true;
    } catch (IOException exception) {
      LOGGER.error("Could not move notebook {} to {}", old, own, exception);
      return false;
    }
  }

  /** The file on this computer for the server the player is in; null when it has no address. */
  private static @Nullable Path serverFile(Minecraft minecraft) {
    ServerData server = minecraft.getCurrentServer();
    if (server == null || server.ip == null) {
      return null;
    }
    Optional<String> name = StoragePaths.serverFileName(server.ip, server.isLan());
    return name.isEmpty()
        ? null
        : minecraft.gameDirectory.toPath().resolve(StoragePaths.SERVERS_FOLDER).resolve(name.get());
  }
}
