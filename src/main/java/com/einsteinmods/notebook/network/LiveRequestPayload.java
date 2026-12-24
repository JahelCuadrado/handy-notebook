package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.NotebookLimits;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: one request about live boards ({@code LiveRequest} as JSON) and, only when a
 * private board becomes a live one, that board ({@code content}, else empty). Sent when the player
 * does something, never per tick.
 *
 * <p>Compatibility: a message this build does not know reads as nothing and is ignored. A change
 * older builds would misread needs a new {@link NotebookNetworking#LIVE_PROTOCOL}: the channel's
 * name changes with it, so builds that do not match simply have no live boards together.
 */
public record LiveRequestPayload(byte[] message, byte[] content) implements CustomPacketPayload {
  private static final int LENGTH_BYTES = 8;

  /** The largest packet, for Fabric's {@code registerLarge}: vanilla's own limit is 32 KB. */
  public static final int MAX_PACKET_BYTES =
      NotebookLimits.MAX_LIVE_MESSAGE_BYTES + NotebookLimits.MAX_LIVE_BOARD_BYTES + LENGTH_BYTES;

  public static final Type<LiveRequestPayload> TYPE =
      new Type<>(NotebookNetworking.id(NotebookNetworking.LIVE_PROTOCOL + "/request"));

  public static final StreamCodec<RegistryFriendlyByteBuf, LiveRequestPayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.byteArray(NotebookLimits.MAX_LIVE_MESSAGE_BYTES),
          LiveRequestPayload::message,
          ByteBufCodecs.byteArray(NotebookLimits.MAX_LIVE_BOARD_BYTES),
          LiveRequestPayload::content,
          LiveRequestPayload::new);

  /** Whether the codec takes it: a bigger one would fail to encode and drop the connection. */
  public boolean fits() {
    return message.length <= NotebookLimits.MAX_LIVE_MESSAGE_BYTES
        && content.length <= NotebookLimits.MAX_LIVE_BOARD_BYTES;
  }

  @Override
  public Type<LiveRequestPayload> type() {
    return TYPE;
  }
}
