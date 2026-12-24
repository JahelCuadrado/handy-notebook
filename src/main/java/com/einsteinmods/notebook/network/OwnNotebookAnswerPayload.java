package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.OwnNotebookStatus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server → client: the answer to {@link OwnNotebookPayload} {@code number}. Only {@link
 * OwnNotebookStatus#FOUND} carries content, the notebook file as it is on the server's disk.
 */
public record OwnNotebookAnswerPayload(int number, OwnNotebookStatus status, byte[] content)
    implements CustomPacketPayload {
  private static final int HEADER_BYTES = 16;

  /** The largest packet, for Fabric's {@code registerLarge}. */
  public static final int MAX_PACKET_BYTES = NotebookLimits.MAX_NOTEBOOK_BYTES + HEADER_BYTES;

  public static final Type<OwnNotebookAnswerPayload> TYPE =
      new Type<>(NotebookNetworking.id(NotebookNetworking.OWN_PROTOCOL + "/answer"));

  public static final StreamCodec<RegistryFriendlyByteBuf, OwnNotebookAnswerPayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.VAR_INT,
          OwnNotebookAnswerPayload::number,
          ByteBufCodecs.VAR_INT.map(OwnNotebookStatus::byNumber, OwnNotebookStatus::ordinal),
          OwnNotebookAnswerPayload::status,
          ByteBufCodecs.byteArray(NotebookLimits.MAX_NOTEBOOK_BYTES),
          OwnNotebookAnswerPayload::content,
          OwnNotebookAnswerPayload::new);

  @Override
  public Type<OwnNotebookAnswerPayload> type() {
    return TYPE;
  }
}
