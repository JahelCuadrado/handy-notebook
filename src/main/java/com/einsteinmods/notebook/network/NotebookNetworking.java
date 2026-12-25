package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.Landmark;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.ShareRateLimit;
import com.einsteinmods.notebook.server.Landmarks;
import com.einsteinmods.notebook.server.LiveBoards;
import com.einsteinmods.notebook.server.OwnNotebooks;
import com.einsteinmods.notebook.server.ShareRelay;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Registers the payloads (on both sides), the server's share relay and its live boards. Handlers
 * run on the server thread; nothing runs per tick.
 */
public final class NotebookNetworking {
  public static final String MOD_ID = "handynotebook";

  /**
   * The live boards' channels are named after their protocol: builds that would not understand each
   * other do not find each other's channel, and have real-time boards off, like a server without
   * Notebook. Raise it when a message or a board changes in a way older builds misread.
   */
  static final String LIVE_PROTOCOL = "live1";

  /** The same for players' own notebooks: without it they stay on the player's computer. */
  static final String OWN_PROTOCOL = "own1";

  /** Asking which structure one is in: without it, quick places are named after the biome. */
  static final String LANDMARK_PROTOCOL = "landmark1";

  private static final long NANOS_PER_MILLI = 1_000_000L;

  /** Fabric's networking: only clients with the received channel get shares. */
  private static final ShareRelay.Network FABRIC =
      new ShareRelay.Network() {
        @Override
        public boolean canReceive(ServerPlayer player) {
          return ServerPlayNetworking.canSend(player, ReceivedNotesPayload.TYPE);
        }

        @Override
        public void send(ServerPlayer player, ReceivedNotesPayload payload) {
          ServerPlayNetworking.send(player, payload);
        }

        @Override
        public void tell(ServerPlayer player, Component message) {
          player.sendSystemMessage(message);
        }
      };

  /** The running server's live boards, null between servers. */
  private static volatile @Nullable LiveBoards liveBoards;

  /** The running server's players' own notebooks, null between servers. */
  private static volatile @Nullable OwnNotebooks ownNotebooks;

  private NotebookNetworking() {}

  /** The running server's live boards, or null between servers (tests play other players). */
  public static @Nullable LiveBoards liveBoards() {
    return liveBoards;
  }

  static Identifier id(String path) {
    return Identifier.fromNamespaceAndPath(MOD_ID, path);
  }

  public static void register() {
    // A share may pass vanilla's 32 KB serverbound limit: Fabric splits it (registerLarge).
    PayloadTypeRegistry.serverboundPlay()
        .registerLarge(
            ShareNotesPayload.TYPE, ShareNotesPayload.CODEC, ShareNotesPayload.MAX_PACKET_BYTES);
    PayloadTypeRegistry.clientboundPlay()
        .register(ReceivedNotesPayload.TYPE, ReceivedNotesPayload.CODEC);

    ShareRelay relay = new ShareRelay(ShareRateLimit.standard(NotebookNetworking::millis), FABRIC);
    ServerPlayNetworking.registerGlobalReceiver(
        ShareNotesPayload.TYPE,
        (payload, context) ->
            relay.handle(context.player(), payload, context.server().getPlayerList().getPlayers()));
    registerOwnNotebooks();
    registerLandmarks();

    // A board does not fit vanilla's 32 KB serverbound limit either.
    PayloadTypeRegistry.serverboundPlay()
        .registerLarge(
            LiveRequestPayload.TYPE, LiveRequestPayload.CODEC, LiveRequestPayload.MAX_PACKET_BYTES);
    PayloadTypeRegistry.clientboundPlay().register(LiveUpdatePayload.TYPE, LiveUpdatePayload.CODEC);
    ServerLifecycleEvents.SERVER_STARTED.register(
        server ->
            liveBoards =
                LiveBoards.open(server, new FabricLive(server), NotebookNetworking::millis));
    ServerLifecycleEvents.SERVER_STOPPED.register(server -> liveBoards = null);
    ServerLifecycleEvents.AFTER_SAVE.register(
        (server, flush, force) -> {
          LiveBoards live = liveBoards;
          if (live != null) {
            live.worldSaved(flush);
          }
        });
    // Not DISCONNECT: a player sent back to the configuration phase leaves without one.
    ServerPlayerEvents.LEAVE.register(
        player -> {
          LiveBoards live = liveBoards;
          if (live != null) {
            live.disconnected(player.getUUID());
          }
        });
    ServerPlayNetworking.registerGlobalReceiver(
        LiveRequestPayload.TYPE,
        (payload, context) -> {
          LiveBoards live = liveBoards;
          if (live != null) {
            live.handle(context.player(), payload);
          }
        });
  }

  /** Which structure a player is in: only the server knows. */
  private static void registerLandmarks() {
    PayloadTypeRegistry.serverboundPlay()
        .register(LandmarkRequestPayload.TYPE, LandmarkRequestPayload.CODEC);
    PayloadTypeRegistry.clientboundPlay()
        .register(LandmarkAnswerPayload.TYPE, LandmarkAnswerPayload.CODEC);
    ShareRateLimit limit =
        new ShareRateLimit(
            NotebookLimits.MAX_LANDMARK_REQUESTS,
            NotebookLimits.LANDMARK_REQUEST_WINDOW_MILLIS,
            NotebookNetworking::millis);
    ServerPlayNetworking.registerGlobalReceiver(
        LandmarkRequestPayload.TYPE,
        (payload, context) -> {
          ServerPlayer player = context.player();
          Landmark landmark =
              limit.tryAcquire(player.getUUID())
                  ? Landmarks.at(player.level(), player.blockPosition())
                  : null;
          context
              .responseSender()
              .sendPacket(
                  new LandmarkAnswerPayload(
                      payload.number(), landmark == null ? "" : landmark.id()));
        });
  }

  /** Players' own notebooks, kept with the world. */
  private static void registerOwnNotebooks() {
    PayloadTypeRegistry.serverboundPlay()
        .registerLarge(
            OwnNotebookPayload.TYPE, OwnNotebookPayload.CODEC, OwnNotebookPayload.MAX_PACKET_BYTES);
    PayloadTypeRegistry.clientboundPlay()
        .registerLarge(
            OwnNotebookAnswerPayload.TYPE,
            OwnNotebookAnswerPayload.CODEC,
            OwnNotebookAnswerPayload.MAX_PACKET_BYTES);
    ServerLifecycleEvents.SERVER_STARTED.register(
        server ->
            ownNotebooks =
                new OwnNotebooks(
                    server.getWorldPath(LevelResource.DATA),
                    Util.ioPool(),
                    (player, answer) -> sendOwn(server, player, answer),
                    NotebookNetworking::millis));
    ServerLifecycleEvents.SERVER_STOPPED.register(server -> ownNotebooks = null);
    ServerLifecycleEvents.AFTER_SAVE.register(
        (server, flush, force) -> {
          OwnNotebooks own = ownNotebooks;
          if (own != null && flush) {
            own.flush();
          }
        });
    ServerPlayNetworking.registerGlobalReceiver(
        OwnNotebookPayload.TYPE,
        (payload, context) -> {
          OwnNotebooks own = ownNotebooks;
          if (own != null) {
            own.handle(context.player().getUUID(), payload);
          }
        });
  }

  /** From an IO thread: answered on the server's, and not at all once it has stopped. */
  private static void sendOwn(MinecraftServer server, UUID id, OwnNotebookAnswerPayload answer) {
    server.execute(
        () -> {
          ServerPlayer player = server.isSameThread() ? server.getPlayerList().getPlayer(id) : null;
          if (player != null && ServerPlayNetworking.canSend(player, answer.type())) {
            ServerPlayNetworking.send(player, answer);
          }
        });
  }

  private static long millis() {
    return System.nanoTime() / NANOS_PER_MILLI;
  }

  /** Fabric's networking for live boards: only clients with their channel are online for them. */
  private record FabricLive(MinecraftServer server) implements LiveBoards.Network {
    @Override
    public @Nullable ServerPlayer player(UUID id) {
      ServerPlayer player = server.getPlayerList().getPlayer(id);
      return player != null && ServerPlayNetworking.canSend(player, LiveUpdatePayload.TYPE)
          ? player
          : null;
    }

    @Override
    public void send(ServerPlayer player, LiveUpdatePayload payload) {
      ServerPlayNetworking.send(player, payload);
    }
  }
}
