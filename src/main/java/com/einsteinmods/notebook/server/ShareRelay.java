package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.ShareRateLimit;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.network.ReceivedNotesPayload;
import com.einsteinmods.notebook.network.ShareNotesPayload;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Passes a share from one player to the players they chose, on the server thread. Nothing received
 * is trusted: a share is refused when its sender shared too often ({@link ShareRateLimit}), when it
 * is over {@link NotebookLimits#MAX_SHARE_BYTES} (checked before reading it and once rewritten), or
 * when it does not read as its kind ({@link SharedContent#decode}, the notebook file's own
 * whitelist and limits). What goes on is the content as read, written again, so another client gets
 * clean data. Players are found by UUID among those online; "everyone" is every other player
 * online. Nobody gets their own share, and only players whose client has Notebook ({@link
 * Network#canReceive}) get it. The sender is always told (a translatable system message, translated
 * by their own client, which has the mod): how many players it went to, or why it was dropped.
 *
 * <p>Cost: nothing per tick. Per share received: one rate check, one read of at most 64 KB, one
 * walk over the players online, and one packet per recipient.
 */
public final class ShareRelay {
  /** What became of a share. */
  public enum Outcome {
    SENT,
    TOO_FAST,
    TOO_BIG,
    INVALID,
    NOBODY
  }

  /** How shares reach players: Fabric's networking in the game, a recorder in tests. */
  public interface Network {
    /** Whether {@code player}'s client has Notebook (it registered the received channel). */
    boolean canReceive(ServerPlayer player);

    void send(ServerPlayer player, ReceivedNotesPayload payload);

    /** Shows {@code message} in {@code player}'s chat. */
    void tell(ServerPlayer player, Component message);
  }

  private static final String SENT_ONE = "notebook.share.sent.one";
  private static final String SENT_MANY = "notebook.share.sent.many";
  private static final String TOO_FAST = "notebook.share.dropped.too_fast";
  private static final String TOO_BIG = "notebook.share.dropped.too_big";
  private static final String INVALID = "notebook.share.dropped.invalid";
  private static final String NOBODY = "notebook.share.dropped.nobody";

  private final ShareRateLimit rateLimit;
  private final Network network;

  public ShareRelay(ShareRateLimit rateLimit, Network network) {
    this.rateLimit = rateLimit;
    this.network = network;
  }

  /**
   * Handles a share {@code sender} sent.
   *
   * @param online the players online now (the server's player list)
   */
  public Outcome handle(ServerPlayer sender, ShareNotesPayload payload, List<ServerPlayer> online) {
    UUID senderId = sender.getUUID();
    if (!rateLimit.tryAcquire(senderId)) {
      return told(
          sender,
          Outcome.TOO_FAST,
          Component.translatable(TOO_FAST, NotebookLimits.MAX_SHARES_PER_WINDOW));
    }
    if (payload.content().length > NotebookLimits.MAX_SHARE_BYTES) {
      return told(sender, Outcome.TOO_BIG, Component.translatable(TOO_BIG));
    }
    Optional<SharedContent> content = SharedContent.decode(payload.kind(), payload.content());
    if (content.isEmpty()) {
      return told(sender, Outcome.INVALID, Component.translatable(INVALID));
    }
    // Reading adds what was left out (default fields, escapes), so the content can grow: one over
    // the
    // limit here would fail to encode for its recipients and disconnect them.
    byte[] clean = content.get().encode();
    if (clean.length > NotebookLimits.MAX_SHARE_BYTES) {
      return told(sender, Outcome.TOO_BIG, Component.translatable(TOO_BIG));
    }
    Set<UUID> chosen = payload.everyone() ? Set.of() : new HashSet<>(payload.recipients());
    ReceivedNotesPayload forward = null;
    int sent = 0;
    for (ServerPlayer player : online) {
      UUID id = player.getUUID();
      if (id.equals(senderId)
          || (!payload.everyone() && !chosen.contains(id))
          || !network.canReceive(player)) {
        continue;
      }
      if (forward == null) {
        forward =
            new ReceivedNotesPayload(
                senderId, sender.getGameProfile().name(), payload.kind(), clean);
      }
      network.send(player, forward);
      sent++;
    }
    return switch (sent) {
      case 0 -> told(sender, Outcome.NOBODY, Component.translatable(NOBODY));
      case 1 -> told(sender, Outcome.SENT, Component.translatable(SENT_ONE));
      default -> told(sender, Outcome.SENT, Component.translatable(SENT_MANY, sent));
    };
  }

  private Outcome told(ServerPlayer sender, Outcome outcome, Component message) {
    network.tell(sender, message);
    return outcome;
  }
}
