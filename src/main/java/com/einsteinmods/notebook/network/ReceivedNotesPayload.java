package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.NotebookLimits;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server → client: player {@code sender} (their UUID {@code senderId}, so the client can leave out
 * players it hides or blocks) shared {@code content} (a {@code SharedContent} of kind number {@code
 * kind}, already checked by the server and checked again by the client). One packet per share and
 * recipient.
 */
public record ReceivedNotesPayload(UUID senderId, String sender, int kind, byte[] content)
    implements CustomPacketPayload {
  /** Longest sender name read; vanilla names have at most 16 characters. */
  public static final int MAX_SENDER_LENGTH = 64;

  public static final Type<ReceivedNotesPayload> TYPE =
      new Type<>(NotebookNetworking.id("received"));

  public static final StreamCodec<RegistryFriendlyByteBuf, ReceivedNotesPayload> CODEC =
      StreamCodec.composite(
          UUIDUtil.STREAM_CODEC,
          ReceivedNotesPayload::senderId,
          ByteBufCodecs.stringUtf8(MAX_SENDER_LENGTH),
          ReceivedNotesPayload::sender,
          ByteBufCodecs.VAR_INT,
          ReceivedNotesPayload::kind,
          ByteBufCodecs.byteArray(NotebookLimits.MAX_SHARE_BYTES),
          ReceivedNotesPayload::content,
          ReceivedNotesPayload::new);

  @Override
  public Type<ReceivedNotesPayload> type() {
    return TYPE;
  }
}
