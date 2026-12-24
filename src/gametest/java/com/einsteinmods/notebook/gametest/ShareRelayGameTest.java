package com.einsteinmods.notebook.gametest;

import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.ShareRateLimit;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.network.ReceivedNotesPayload;
import com.einsteinmods.notebook.network.ShareNotesPayload;
import com.einsteinmods.notebook.server.ShareRelay;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;

/**
 * The server's share relay with real (fake) server players: who gets a share, and which shares are
 * dropped. Fake players have no client, so the relay's network is a recorder that treats the
 * players in {@code withMod} as clients with Notebook.
 */
public final class ShareRelayGameTest {
  private static final SharedContent CARD =
      SharedContent.card(new Card("Iron farm", "Needs villagers", false), List.of());

  /** Cards of blank-default subtasks that fit in a share as sent, but not once rewritten. */
  private static final int GROWING_CARDS = 90;

  /** A recorder in place of Fabric's networking. */
  private static final class Recorder implements ShareRelay.Network {
    private final Set<ServerPlayer> withMod = new HashSet<>();
    private final List<ServerPlayer> receivers = new ArrayList<>();
    private final List<ReceivedNotesPayload> payloads = new ArrayList<>();
    private final List<ServerPlayer> told = new ArrayList<>();
    private final List<Component> messages = new ArrayList<>();

    @Override
    public boolean canReceive(ServerPlayer player) {
      return withMod.contains(player);
    }

    @Override
    public void send(ServerPlayer player, ReceivedNotesPayload payload) {
      receivers.add(player);
      payloads.add(payload);
    }

    @Override
    public void tell(ServerPlayer player, Component message) {
      told.add(player);
      messages.add(message);
    }
  }

  private long now = 1_000_000L;

  private static ServerPlayer player(GameTestHelper helper, String name) {
    return FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
  }

  private static ShareNotesPayload shareWith(ServerPlayer... recipients) {
    List<UUID> ids = new ArrayList<>();
    for (ServerPlayer recipient : recipients) {
      ids.add(recipient.getUUID());
    }
    return new ShareNotesPayload(false, ids, CARD.kind().ordinal(), CARD.encode());
  }

  private ShareRelay relay(Recorder recorder) {
    return new ShareRelay(ShareRateLimit.standard(() -> now), recorder);
  }

  @GameTest
  public void aShareReachesOnlyTheChosenPlayers(GameTestHelper helper) {
    ServerPlayer alex = player(helper, "alex");
    ServerPlayer bea = player(helper, "bea");
    ServerPlayer carl = player(helper, "carl");
    Recorder recorder = new Recorder();
    recorder.withMod.addAll(List.of(alex, bea, carl));

    ShareRelay.Outcome outcome =
        relay(recorder).handle(alex, shareWith(bea, alex), List.of(alex, bea, carl));

    helper.assertTrue(outcome == ShareRelay.Outcome.SENT, "sent, was " + outcome);
    helper.assertTrue(recorder.receivers.equals(List.of(bea)), "only Bea, never the sender");
    ReceivedNotesPayload received = recorder.payloads.getFirst();
    helper.assertTrue(received.sender().equals("alex"), "named by the sender's name");
    helper.assertTrue(received.senderId().equals(alex.getUUID()), "with the sender's UUID");
    SharedContent content = SharedContent.decode(received.kind(), received.content()).orElseThrow();
    helper.assertTrue(content.content().equals(CARD.content()), "the card arrives whole");
    helper.assertTrue(recorder.told.equals(List.of(alex)), "only the sender is told");
    helper.assertTrue(
        recorder.messages.equals(List.of(Component.translatable("notebook.share.sent.one"))),
        "sent to 1 player, was " + recorder.messages);
    helper.succeed();
  }

  @GameTest
  public void everyoneMeansEveryOtherPlayerWithTheMod(GameTestHelper helper) {
    ServerPlayer alex = player(helper, "alex");
    ServerPlayer bea = player(helper, "bea");
    ServerPlayer carl = player(helper, "carl");
    ServerPlayer dani = player(helper, "dani");
    Recorder recorder = new Recorder();
    recorder.withMod.addAll(List.of(alex, bea, carl));
    ShareNotesPayload everyone =
        new ShareNotesPayload(true, List.of(), CARD.kind().ordinal(), CARD.encode());

    ShareRelay.Outcome outcome =
        relay(recorder).handle(alex, everyone, List.of(alex, bea, carl, dani));

    helper.assertTrue(outcome == ShareRelay.Outcome.SENT, "sent, was " + outcome);
    helper.assertTrue(
        recorder.receivers.equals(List.of(bea, carl)),
        "one each to Bea and Carl; Dani has no Notebook, Alex sent it");
    helper.assertTrue(
        recorder.messages.equals(List.of(Component.translatable("notebook.share.sent.many", 2))),
        "counts who got it, not who is online, was " + recorder.messages);
    helper.succeed();
  }

  @GameTest
  public void theSixthShareInAMinuteIsDropped(GameTestHelper helper) {
    ServerPlayer alex = player(helper, "alex");
    ServerPlayer bea = player(helper, "bea");
    Recorder recorder = new Recorder();
    recorder.withMod.add(bea);
    ShareRelay relay = relay(recorder);
    List<ServerPlayer> online = List.of(alex, bea);
    for (int share = 0; share < NotebookLimits.MAX_SHARES_PER_WINDOW; share++) {
      helper.assertTrue(
          relay.handle(alex, shareWith(bea), online) == ShareRelay.Outcome.SENT, "share " + share);
      now += 1_000;
    }

    ShareRelay.Outcome sixth = relay.handle(alex, shareWith(bea), online);

    helper.assertTrue(sixth == ShareRelay.Outcome.TOO_FAST, "too fast, was " + sixth);
    helper.assertTrue(recorder.receivers.size() == NotebookLimits.MAX_SHARES_PER_WINDOW, "5 sent");
    now += NotebookLimits.SHARE_WINDOW_MILLIS;
    helper.assertTrue(
        relay.handle(alex, shareWith(bea), online) == ShareRelay.Outcome.SENT, "a minute later");
    helper.succeed();
  }

  @GameTest
  public void sharesOverTheSizeLimitAreDropped(GameTestHelper helper) {
    ServerPlayer alex = player(helper, "alex");
    ServerPlayer bea = player(helper, "bea");
    Recorder recorder = new Recorder();
    recorder.withMod.add(bea);
    ShareNotesPayload big =
        new ShareNotesPayload(
            false,
            List.of(bea.getUUID()),
            CARD.kind().ordinal(),
            new byte[NotebookLimits.MAX_SHARE_BYTES + 1]);

    ShareRelay.Outcome outcome = relay(recorder).handle(alex, big, List.of(alex, bea));

    helper.assertTrue(outcome == ShareRelay.Outcome.TOO_BIG, "too big, was " + outcome);
    helper.assertTrue(recorder.receivers.isEmpty(), "nothing sent");
    helper.succeed();
  }

  /** Rewriting adds each subtask's "done": forwarding it would disconnect who gets it. */
  @GameTest
  public void sharesThatGrowOverTheLimitWhenRewrittenAreDropped(GameTestHelper helper) {
    ServerPlayer alex = player(helper, "alex");
    ServerPlayer bea = player(helper, "bea");
    Recorder recorder = new Recorder();
    recorder.withMod.add(bea);
    String subtasks =
        String.join(",", Collections.nCopies(NotebookLimits.MAX_SUBTASKS, "{\"text\":\"a\"}"));
    String card = "{\"title\":\"c\",\"subtasks\":[" + subtasks + "]}";
    String json =
        "{\"version\":1,\"boards\":[{\"title\":\"b\",\"columns\":[{\"title\":\"c\",\"cards\":["
            + String.join(",", Collections.nCopies(GROWING_CARDS, card))
            + "]}]}]}";
    byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
    helper.assertTrue(bytes.length <= NotebookLimits.MAX_SHARE_BYTES, "arrives within the limit");
    int column = SharedContent.Kind.COLUMN.ordinal();
    helper.assertTrue(
        SharedContent.decode(column, bytes).orElseThrow().encode().length
            > NotebookLimits.MAX_SHARE_BYTES,
        "and grows past it");

    ShareRelay.Outcome outcome =
        relay(recorder)
            .handle(
                alex, new ShareNotesPayload(true, List.of(), column, bytes), List.of(alex, bea));

    helper.assertTrue(outcome == ShareRelay.Outcome.TOO_BIG, "too big, was " + outcome);
    helper.assertTrue(recorder.receivers.isEmpty(), "nothing sent");
    helper.succeed();
  }

  @GameTest
  public void payloadsSurviveTheWireAndRefuseMoreThanTheirLimits(GameTestHelper helper) {
    byte[] full = new byte[NotebookLimits.MAX_SHARE_BYTES];
    Arrays.fill(full, (byte) 'x');
    List<UUID> recipients = List.of(UUID.randomUUID(), UUID.randomUUID());

    ShareNotesPayload share = new ShareNotesPayload(false, recipients, 1, full);
    ShareNotesPayload shareBack = roundTrip(helper, ShareNotesPayload.CODEC, share);
    helper.assertTrue(
        !shareBack.everyone()
            && shareBack.recipients().equals(recipients)
            && shareBack.kind() == 1
            && Arrays.equals(shareBack.content(), full),
        "a full share arrives whole");

    ReceivedNotesPayload received =
        new ReceivedNotesPayload(recipients.getFirst(), "alex", 2, full);
    ReceivedNotesPayload receivedBack = roundTrip(helper, ReceivedNotesPayload.CODEC, received);
    helper.assertTrue(
        receivedBack.senderId().equals(received.senderId())
            && receivedBack.sender().equals("alex")
            && receivedBack.kind() == 2
            && Arrays.equals(receivedBack.content(), full),
        "a full received share arrives whole");

    helper.assertTrue(
        refuses(
            helper,
            ShareNotesPayload.CODEC,
            new ShareNotesPayload(
                true, List.of(), 0, new byte[ShareNotesPayload.MAX_CONTENT_BYTES + 1])),
        "more content than the codec reads");
    helper.assertTrue(
        refuses(
            helper,
            ShareNotesPayload.CODEC,
            new ShareNotesPayload(
                false,
                Collections.nCopies(NotebookLimits.MAX_SHARE_RECIPIENTS + 1, UUID.randomUUID()),
                0,
                CARD.encode())),
        "too many recipients");
    helper.succeed();
  }

  private static <T> T roundTrip(
      GameTestHelper helper, StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
    RegistryFriendlyByteBuf buffer =
        new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
    try {
      codec.encode(buffer, payload);
      T back = codec.decode(buffer);
      helper.assertTrue(buffer.readableBytes() == 0, "read to the end");
      return back;
    } finally {
      buffer.release();
    }
  }

  private static <T> boolean refuses(
      GameTestHelper helper, StreamCodec<RegistryFriendlyByteBuf, T> codec, T payload) {
    try {
      roundTrip(helper, codec, payload);
      return false;
    } catch (EncoderException | DecoderException refused) {
      return true;
    }
  }

  @GameTest
  public void unreadableOrUndeliverableSharesAreDropped(GameTestHelper helper) {
    ServerPlayer alex = player(helper, "alex");
    ServerPlayer bea = player(helper, "bea");
    ServerPlayer carl = player(helper, "carl");
    Recorder recorder = new Recorder();
    recorder.withMod.add(bea);
    ShareRelay relay = relay(recorder);
    List<ServerPlayer> online = List.of(alex, bea, carl);

    ShareNotesPayload garbage =
        new ShareNotesPayload(
            false, List.of(bea.getUUID()), CARD.kind().ordinal(), new byte[] {'{', 'x'});
    helper.assertTrue(
        relay.handle(alex, garbage, online) == ShareRelay.Outcome.INVALID, "unreadable");
    helper.assertTrue(
        relay.handle(alex, shareWith(carl), online) == ShareRelay.Outcome.NOBODY,
        "Carl has no Notebook");
    helper.assertTrue(
        relay.handle(alex, shareWith(alex), online) == ShareRelay.Outcome.NOBODY,
        "only to oneself");
    ShareNotesPayload gone =
        new ShareNotesPayload(false, List.of(UUID.randomUUID()), 0, CARD.encode());
    helper.assertTrue(
        relay.handle(alex, gone, online) == ShareRelay.Outcome.NOBODY, "a player who left");
    helper.assertTrue(recorder.receivers.isEmpty(), "nothing sent");
    Component nobody = Component.translatable("notebook.share.dropped.nobody");
    helper.assertTrue(
        recorder.messages.equals(
            List.of(
                Component.translatable("notebook.share.dropped.invalid"), nobody, nobody, nobody)),
        "the sender is told why, was " + recorder.messages);
    helper.succeed();
  }
}
