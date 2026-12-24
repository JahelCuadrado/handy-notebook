package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.NotebookFormatException;
import com.einsteinmods.notebook.core.NotebookJson;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.OwnNotebookStatus;
import com.einsteinmods.notebook.core.ShareRateLimit;
import com.einsteinmods.notebook.core.StoragePaths;
import com.einsteinmods.notebook.network.OwnNotebookAnswerPayload;
import com.einsteinmods.notebook.network.OwnNotebookPayload;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import org.slf4j.Logger;

/**
 * Every player's own notebook, kept with the world like their inventory: one file each, named by
 * their id ({@link StoragePaths#playerFile}), so it is the same whoever hosts the world. A player
 * only ever reads and writes the file of the id they joined with. Whoever hosts from their own game
 * reads and writes that same file directly ({@code NotebookStore}).
 *
 * <p>Requests come on the server thread; files are read and written on {@code io}, one after
 * another, so a request always sees what the one before it left. Cost: nothing per tick; one small
 * file read per player who joins and one written per change they make.
 */
public final class OwnNotebooks {
  private static final Logger LOGGER = LogUtils.getLogger();
  private static final byte[] NO_CONTENT = new byte[0];

  /** Sends an answer, on whatever thread the file work ended. */
  @FunctionalInterface
  public interface Reply {
    void send(UUID player, OwnNotebookAnswerPayload answer);
  }

  private final Path dataFolder;
  private final Executor io;
  private final Reply reply;
  private final ShareRateLimit rateLimit;
  private CompletableFuture<Void> last = CompletableFuture.completedFuture(null);

  /**
   * @param dataFolder the world's {@code data} folder
   * @param clock a monotonic clock in milliseconds
   */
  public OwnNotebooks(Path dataFolder, Executor io, Reply reply, LongSupplier clock) {
    this.dataFolder = dataFolder;
    this.io = io;
    this.reply = reply;
    this.rateLimit =
        new ShareRateLimit(
            NotebookLimits.MAX_NOTEBOOK_REQUESTS,
            NotebookLimits.NOTEBOOK_REQUEST_WINDOW_MILLIS,
            clock);
  }

  public void handle(UUID player, OwnNotebookPayload request) {
    if (!rateLimit.tryAcquire(player)) {
      answer(
          player,
          request,
          request.save() ? OwnNotebookStatus.NOT_STORED : OwnNotebookStatus.UNREADABLE);
      return;
    }
    Path file = StoragePaths.playerFile(dataFolder, player);
    last =
        last.thenRunAsync(
            () -> {
              if (request.save()) {
                answer(player, request, store(file, request.content()));
              } else {
                reply.send(player, read(file, request.number()));
              }
            },
            io);
  }

  /** Waits for the files (the server is stopping, or {@code /save-all flush}). */
  public void flush() {
    last.join();
  }

  private void answer(UUID player, OwnNotebookPayload request, OwnNotebookStatus status) {
    reply.send(player, new OwnNotebookAnswerPayload(request.number(), status, NO_CONTENT));
  }

  private static OwnNotebookAnswerPayload read(Path file, int number) {
    try {
      if (!Files.exists(file)) {
        return new OwnNotebookAnswerPayload(number, OwnNotebookStatus.NONE, NO_CONTENT);
      }
      if (Files.size(file) > NotebookLimits.MAX_NOTEBOOK_BYTES) {
        LOGGER.error("Notebook {} is too big to send to its player", file);
        return new OwnNotebookAnswerPayload(number, OwnNotebookStatus.UNREADABLE, NO_CONTENT);
      }
      NotebookFile.Loaded loaded = NotebookFile.load(file, Instant.now());
      if (loaded.status() == NotebookFile.Status.RECOVERED) {
        LOGGER.warn("Damaged notebook {} was set aside as {}", file, loaded.badCopy());
        Files.delete(file); // Its copy stays; asking again must not make another.
        return new OwnNotebookAnswerPayload(number, OwnNotebookStatus.RECOVERED, NO_CONTENT);
      }
      return new OwnNotebookAnswerPayload(
          number, OwnNotebookStatus.FOUND, Files.readAllBytes(file));
    } catch (IOException | RuntimeException exception) {
      LOGGER.error("Could not read notebook {}", file, exception);
      return new OwnNotebookAnswerPayload(number, OwnNotebookStatus.UNREADABLE, NO_CONTENT);
    }
  }

  /** Only what reads as a notebook is stored, as it came: a newer client may write more fields. */
  private static OwnNotebookStatus store(Path file, byte[] content) {
    try {
      NotebookJson.parse(new String(content, StandardCharsets.UTF_8));
      NotebookFile.writeAtomically(file, content);
      return OwnNotebookStatus.STORED;
    } catch (NotebookFormatException invalid) {
      LOGGER.warn("Refused a notebook for {} that does not read", file);
    } catch (IOException | RuntimeException exception) {
      LOGGER.error("Could not save notebook {}", file, exception);
    }
    return OwnNotebookStatus.NOT_STORED;
  }
}
