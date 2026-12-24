package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.NotebookLimits;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server → client: one piece of news about live boards ({@code LiveUpdate} as JSON) and, when a
 * board is opened or goes back to its owner, the whole board ({@code content}, else empty). See
 * {@link LiveRequestPayload} for what happens between different builds. Fits vanilla's 1 MB
 * clientbound limit, so it needs no splitting.
 */
public record LiveUpdatePayload(byte[] message, byte[] content) implements CustomPacketPayload {
  public static final Type<LiveUpdatePayload> TYPE =
      new Type<>(NotebookNetworking.id(NotebookNetworking.LIVE_PROTOCOL + "/update"));

  public static final StreamCodec<RegistryFriendlyByteBuf, LiveUpdatePayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.byteArray(NotebookLimits.MAX_LIVE_MESSAGE_BYTES),
          LiveUpdatePayload::message,
          ByteBufCodecs.byteArray(NotebookLimits.MAX_LIVE_BOARD_BYTES),
          LiveUpdatePayload::content,
          LiveUpdatePayload::new);

  /** Whether the codec takes it: a bigger one would fail to encode and disconnect who gets it. */
  public boolean fits() {
    return message.length <= NotebookLimits.MAX_LIVE_MESSAGE_BYTES
        && content.length <= NotebookLimits.MAX_LIVE_BOARD_BYTES;
  }

  @Override
  public Type<LiveUpdatePayload> type() {
    return TYPE;
  }
}
