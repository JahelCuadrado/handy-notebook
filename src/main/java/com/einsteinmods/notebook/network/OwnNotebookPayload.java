package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.NotebookLimits;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: this player's own notebook, to be kept with the world, or a request for it
 * ({@code save} false, no content). Asked for on joining; sent after a change, one at a time.
 *
 * @param number comes back in the answer
 */
public record OwnNotebookPayload(int number, boolean save, byte[] content)
    implements CustomPacketPayload {
  private static final int HEADER_BYTES = 16;

  /** The largest packet, for Fabric's {@code registerLarge}: vanilla's own limit is 32 KB. */
  public static final int MAX_PACKET_BYTES = NotebookLimits.MAX_NOTEBOOK_BYTES + HEADER_BYTES;

  public static final Type<OwnNotebookPayload> TYPE =
      new Type<>(NotebookNetworking.id(NotebookNetworking.OWN_PROTOCOL + "/request"));

  public static final StreamCodec<RegistryFriendlyByteBuf, OwnNotebookPayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.VAR_INT,
          OwnNotebookPayload::number,
          ByteBufCodecs.BOOL,
          OwnNotebookPayload::save,
          ByteBufCodecs.byteArray(NotebookLimits.MAX_NOTEBOOK_BYTES),
          OwnNotebookPayload::content,
          OwnNotebookPayload::new);

  /** Whether the codec takes it: a bigger one would fail to encode and drop the connection. */
  public boolean fits() {
    return content.length <= NotebookLimits.MAX_NOTEBOOK_BYTES;
  }

  @Override
  public Type<OwnNotebookPayload> type() {
    return TYPE;
  }
}
