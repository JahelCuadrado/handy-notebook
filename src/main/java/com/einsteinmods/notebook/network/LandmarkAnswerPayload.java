package com.einsteinmods.notebook.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server → client: the answer to a {@link LandmarkRequestPayload}.
 *
 * @param landmark a {@code Landmark}'s id, or empty when the player is in none
 */
public record LandmarkAnswerPayload(int number, String landmark) implements CustomPacketPayload {
  private static final int MAX_ID_LENGTH = 64;

  public static final Type<LandmarkAnswerPayload> TYPE =
      new Type<>(NotebookNetworking.id(NotebookNetworking.LANDMARK_PROTOCOL + "/answer"));

  public static final StreamCodec<RegistryFriendlyByteBuf, LandmarkAnswerPayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.VAR_INT,
          LandmarkAnswerPayload::number,
          ByteBufCodecs.stringUtf8(MAX_ID_LENGTH),
          LandmarkAnswerPayload::landmark,
          LandmarkAnswerPayload::new);

  @Override
  public Type<LandmarkAnswerPayload> type() {
    return TYPE;
  }
}
