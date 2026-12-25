package com.einsteinmods.notebook.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: which structure this player is in. It says no position: the server answers for
 * where it knows the player to be, so nobody can look for structures from afar with it.
 *
 * @param number comes back in the answer
 */
public record LandmarkRequestPayload(int number) implements CustomPacketPayload {
  public static final Type<LandmarkRequestPayload> TYPE =
      new Type<>(NotebookNetworking.id(NotebookNetworking.LANDMARK_PROTOCOL + "/request"));

  public static final StreamCodec<RegistryFriendlyByteBuf, LandmarkRequestPayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.VAR_INT, LandmarkRequestPayload::number, LandmarkRequestPayload::new);

  @Override
  public Type<LandmarkRequestPayload> type() {
    return TYPE;
  }
}
