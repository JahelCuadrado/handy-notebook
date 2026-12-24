package com.einsteinmods.notebook.network;

import com.einsteinmods.notebook.core.NotebookLimits;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: share {@code content} (a {@code SharedContent} of kind number {@code kind}) with
 * the players {@code recipients}, or with every other player when {@code everyone}. Sent once per
 * press of Send, never per tick. Nothing in it is trusted: the server reads the content as a
 * notebook file is read ({@code ShareRelay}).
 *
 * <p>The codec refuses (and the connection drops) more than {@link
 * NotebookLimits#MAX_SHARE_RECIPIENTS} recipients or more than {@link #MAX_CONTENT_BYTES} of
 * content, before reading them; content over {@link NotebookLimits#MAX_SHARE_BYTES} but within that
 * bound is read only to be refused politely (the sender is told it is too big).
 */
public record ShareNotesPayload(boolean everyone, List<UUID> recipients, int kind, byte[] content)
    implements CustomPacketPayload {
  /** Largest content the codec reads: twice the share limit, so a bigger share gets a message. */
  public static final int MAX_CONTENT_BYTES = NotebookLimits.MAX_SHARE_BYTES * 2;

  private static final int UUID_BYTES = 16;
  private static final int HEADER_BYTES = 32;

  /** The largest packet: content, recipients, and room for lengths and flags. */
  public static final int MAX_PACKET_BYTES =
      MAX_CONTENT_BYTES + NotebookLimits.MAX_SHARE_RECIPIENTS * UUID_BYTES + HEADER_BYTES;

  public static final Type<ShareNotesPayload> TYPE = new Type<>(NotebookNetworking.id("share"));

  public static final StreamCodec<RegistryFriendlyByteBuf, ShareNotesPayload> CODEC =
      StreamCodec.composite(
          ByteBufCodecs.BOOL,
          ShareNotesPayload::everyone,
          UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(NotebookLimits.MAX_SHARE_RECIPIENTS)),
          ShareNotesPayload::recipients,
          ByteBufCodecs.VAR_INT,
          ShareNotesPayload::kind,
          ByteBufCodecs.byteArray(MAX_CONTENT_BYTES),
          ShareNotesPayload::content,
          ShareNotesPayload::new);

  public ShareNotesPayload {
    recipients = List.copyOf(recipients);
  }

  @Override
  public Type<ShareNotesPayload> type() {
    return TYPE;
  }
}
