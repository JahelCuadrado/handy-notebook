package com.einsteinmods.notebook.gametest;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveJson;
import com.einsteinmods.notebook.core.LiveMessages;
import com.einsteinmods.notebook.core.LiveRefusal;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NotebookFile;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.network.LiveRequestPayload;
import com.einsteinmods.notebook.network.LiveUpdatePayload;
import com.einsteinmods.notebook.server.LiveBoards;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Live boards on a real server with (fake) players and a real save, in a folder of each test's own:
 * the rules themselves are in {@code LiveHubTest}; here, that they hold through the payloads, the
 * server thread and the file. Fake players have no client, so the network is a recorder.
 */
public final class LiveBoardsGameTest {
  private static final byte[] NOTHING = new byte[0];
  private static final Place HUB = new Place("hub", "Hub", 1, 70, 2, Place.NETHER, "", null);
  private static final String BAD_MARK = ".bad-";

  private record Sent(ServerPlayer to, LiveUpdate update, byte[] content) {}

  /** One server start: its boards, who is online and what they were sent. */
  private static final class World implements LiveBoards.Network {
    private final GameTestHelper helper;
    private final Path folder;
    private final LiveBoards boards;
    private final Map<UUID, ServerPlayer> online = new LinkedHashMap<>();
    private final List<Sent> sent = new ArrayList<>();
    private long now;

    private World(GameTestHelper helper, Path folder) {
      this.helper = helper;
      this.folder = folder;
      MinecraftServer server = helper.getLevel().getServer();
      boards = LiveBoards.open(server, folder, this, () -> now);
    }

    @Override
    public @Nullable ServerPlayer player(UUID id) {
      return online.get(id);
    }

    @Override
    public void send(ServerPlayer player, LiveUpdatePayload payload) {
      // Through the real codec, as the connection would.
      RegistryFriendlyByteBuf buffer =
          new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
      LiveUpdatePayload.CODEC.encode(buffer, payload);
      LiveUpdatePayload back = LiveUpdatePayload.CODEC.decode(buffer);
      buffer.release();
      sent.add(
          new Sent(player, LiveMessages.readUpdate(back.message()).orElseThrow(), back.content()));
    }

    private ServerPlayer join(String name) {
      ServerPlayer player =
          FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
      online.put(player.getUUID(), player);
      return player;
    }

    private void leave(ServerPlayer player) {
      online.remove(player.getUUID());
      boards.disconnected(player.getUUID());
    }

    private void ask(ServerPlayer from, LiveRequest request) {
      ask(from, request, NOTHING);
    }

    private void ask(ServerPlayer from, LiveRequest request, byte[] content) {
      now += 1_000;
      boards.handle(from, new LiveRequestPayload(LiveMessages.write(request), content));
    }

    private <T extends LiveUpdate> List<T> got(ServerPlayer who, Class<T> kind) {
      return sent.stream()
          .filter(each -> each.to() == who && kind.isInstance(each.update()))
          .map(each -> kind.cast(each.update()))
          .toList();
    }

    private <T extends LiveUpdate> T last(ServerPlayer who, Class<T> kind) {
      List<T> all = got(who, kind);
      helper.assertTrue(!all.isEmpty(), "a " + kind.getSimpleName() + " for " + who);
      return all.getLast();
    }

    private LiveContent open(ServerPlayer who, String board) {
      ask(who, new LiveRequest.View(board));
      return LiveJson.read(sent.getLast().content()).orElseThrow();
    }
  }

  private static World world(GameTestHelper helper) {
    try {
      return new World(helper, Files.createTempDirectory("notebook-live"));
    } catch (IOException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static byte[] board() {
    Card linked = new Card("Farm", "Near the hub", false, null, "", List.of(), "hub");
    Column todo = new Column("To do", List.of(linked, new Card("Two", "", false)));
    return SharedContent.board(new Board("Base", List.of(todo, Column.named("Done"))), List.of(HUB))
        .encode();
  }

  private static LiveRequest.Guest guest(ServerPlayer player, LiveRole role) {
    return new LiveRequest.Guest(player.getUUID(), role);
  }

  /** The whole life of a board, one step per answer of the disk. */
  @GameTest(maxTicks = 200)
  public void aBoardIsSharedEditedSavedAndGivenBack(GameTestHelper helper) {
    World world = world(helper);
    ServerPlayer alex = world.join("alex");
    ServerPlayer bea = world.join("bea");
    ServerPlayer carl = world.join("carl");
    world.ask(
        alex,
        new LiveRequest.Create(1, List.of(guest(bea, LiveRole.EDIT), guest(carl, LiveRole.VIEW))),
        board());
    // A quick disk may have answered already, but never before the file is there.
    helper.assertTrue(
        world.got(alex, LiveUpdate.Created.class).isEmpty() || Files.exists(world.boards.file()),
        "not confirmed before it is on disk");

    helper
        .startSequence()
        .thenWaitUntil(
            () ->
                helper.assertTrue(
                    !world.got(alex, LiveUpdate.Created.class).isEmpty(), "the disk answers"))
        .thenExecute(
            () -> {
              helper.assertTrue(Files.exists(world.boards.file()), "the file is there");
              String id = world.last(alex, LiveUpdate.Created.class).board();
              world.ask(bea, new LiveRequest.Accept(id));
              world.ask(carl, new LiveRequest.Accept(id));
              checkEditing(helper, world, id, alex, bea, carl);
              world.boards.worldSaved(true);
              checkRestart(helper, world, id, alex, bea, carl);
            })
        .thenSucceed();
  }

  private static void checkEditing(
      GameTestHelper helper,
      World world,
      String id,
      ServerPlayer alex,
      ServerPlayer bea,
      ServerPlayer carl) {
    LiveContent seen = world.open(alex, id);
    helper.assertTrue(world.open(bea, id).equals(seen), "the same board for Bea");
    helper.assertTrue(world.open(carl, id).equals(seen), "and for Carl");
    helper.assertTrue(seen.places().equals(List.of(HUB)), "the linked place came along");
    String one = seen.columns().getFirst().cards().getFirst().id();
    String two = seen.columns().getFirst().cards().get(1).id();
    String done = seen.columns().get(1).id();

    world.ask(carl, new LiveRequest.Change(id, 1, new BoardChange.DeleteCard(one)));
    LiveUpdate.Refused looksOnly = world.last(carl, LiveUpdate.Refused.class);
    helper.assertTrue(looksOnly.why() == LiveRefusal.NOT_ALLOWED, "Carl only looks");

    world.ask(alex, new LiveRequest.Change(id, 2, new BoardChange.MoveCard(one, done, "")));
    world.ask(bea, new LiveRequest.Change(id, 3, new BoardChange.MoveCard(two, done, "")));
    LiveContent after = world.open(alex, id);
    helper.assertTrue(after.columns().get(1).cards().size() == 2, "both moves happened");
    helper.assertTrue(world.open(bea, id).equals(after), "and everyone has the same");

    world.ask(bea, new LiveRequest.Edit(id, one));
    world.ask(alex, new LiveRequest.Edit(id, one));
    LiveUpdate.Refused locked = world.last(alex, LiveUpdate.Refused.class);
    helper.assertTrue(
        locked.why() == LiveRefusal.LOCKED && locked.who().equals("bea"), "Bea is editing it");
    world.leave(bea);
    helper.assertTrue(
        world.last(alex, LiveUpdate.Editor.class).who().isEmpty(), "until she disconnects");
    world.ask(alex, new LiveRequest.Edit(id, one));
    helper.assertTrue(
        world.last(alex, LiveUpdate.EditGranted.class).card().equals(one), "then Alex can");
    world.online.put(bea.getUUID(), bea);
  }

  /** The same folder opened by another server: boards and permissions are there; then give back. */
  private static void checkRestart(
      GameTestHelper helper,
      World before,
      String id,
      ServerPlayer alex,
      ServerPlayer bea,
      ServerPlayer carl) {
    LiveContent content = before.open(alex, id);
    World world = new World(helper, before.folder);
    // The owner is not there: the others go on.
    world.online.put(bea.getUUID(), bea);
    world.online.put(carl.getUUID(), carl);
    helper.assertTrue(world.open(bea, id).equals(content), "the board survived the restart");
    world.ask(carl, new LiveRequest.Change(id, 1, new BoardChange.RenameBoard("x", "")));
    helper.assertTrue(
        world.last(carl, LiveUpdate.Refused.class).why() == LiveRefusal.NOT_ALLOWED,
        "and so did the permissions");
    world.ask(bea, new LiveRequest.Change(id, 1, new BoardChange.RenameBoard("Latest", "")));
    world.leave(carl);

    world.online.put(alex.getUUID(), alex);
    world.ask(alex, new LiveRequest.Stop(id));
    helper.assertTrue(world.last(alex, LiveUpdate.Final.class).board().equals(id), "sent back");
    helper.assertTrue(
        LiveJson.read(world.sent.getLast().content()).orElseThrow().title().equals("Latest"),
        "with the latest content");
    helper.assertTrue(world.got(bea, LiveUpdate.Unlisted.class).isEmpty(), "kept until confirmed");
    world.ask(alex, new LiveRequest.StopDone(id));
    helper.assertTrue(
        world.last(bea, LiveUpdate.Unlisted.class).reason() == LiveUpdate.Reason.STOPPED,
        "Bea is told");
    world.boards.worldSaved(true);

    World last = new World(helper, before.folder);
    last.online.put(carl.getUUID(), carl);
    last.ask(carl, new LiveRequest.Hello());
    helper.assertTrue(
        last.last(carl, LiveUpdate.Boards.class).entries().isEmpty(), "the board is gone");
    helper.assertTrue(
        last.last(carl, LiveUpdate.Unlisted.class).title().equals("Latest"),
        "Carl, who was away, is told when he comes back");
  }

  @GameTest
  public void aDamagedFileIsSetAsideNotLost(GameTestHelper helper) throws IOException {
    World empty = world(helper);
    Path file = empty.boards.file();
    byte[] damaged = {0x1f, (byte) 0x8b, 1, 2, 3};
    Files.createDirectories(file.getParent());
    Files.write(file, damaged);

    World world = new World(helper, empty.folder);
    world.boards.worldSaved(true);

    try (Stream<Path> files = Files.list(file.getParent())) {
      List<Path> bad =
          files.filter(path -> path.getFileName().toString().contains(BAD_MARK)).toList();
      helper.assertTrue(bad.size() == 1, "one copy set aside, was " + bad);
      helper.assertTrue(Arrays.equals(Files.readAllBytes(bad.getFirst()), damaged), "as it was");
    }
    ServerPlayer alex = world.join("alex");
    world.ask(alex, new LiveRequest.Hello());
    helper.assertTrue(
        world.last(alex, LiveUpdate.Boards.class).entries().isEmpty(), "and sharing works");
    helper.succeed();
  }

  /** A write cut short (here, one that cannot even start) leaves the last whole file in place. */
  @GameTest(maxTicks = 200)
  public void aFailedSaveKeepsTheLastOneAndIsTriedAgain(GameTestHelper helper) throws IOException {
    World world = world(helper);
    ServerPlayer alex = world.join("alex");
    world.ask(alex, new LiveRequest.Create(1, List.of()), board());
    Path file = world.boards.file();
    Path temp = file.resolveSibling(file.getFileName() + NotebookFile.TEMP_SUFFIX);
    helper
        .startSequence()
        .thenWaitUntil(
            () ->
                helper.assertTrue(
                    !world.got(alex, LiveUpdate.Created.class).isEmpty(), "the disk answers"))
        .thenExecute(
            () -> {
              String id = world.last(alex, LiveUpdate.Created.class).board();
              try {
                Files.createDirectories(temp.resolve("in the way"));
                world.ask(
                    alex, new LiveRequest.Change(id, 1, new BoardChange.RenameBoard("New", "")));
                world.boards.worldSaved(true);
                helper.assertTrue(title(helper, world, alex, id).equals("Base"), "the last one");
                Files.delete(temp.resolve("in the way"));
                Files.delete(temp);
              } catch (IOException exception) {
                throw new IllegalStateException(exception);
              }
              world.boards.worldSaved(true);
              helper.assertTrue(title(helper, world, alex, id).equals("New"), "saved next time");
            })
        .thenSucceed();
  }

  /** The board's title for a server started now on the same folder. */
  private static String title(GameTestHelper helper, World world, ServerPlayer who, String board) {
    World next = new World(helper, world.folder);
    next.online.put(who.getUUID(), who);
    return next.open(who, board).title();
  }

  @GameTest(maxTicks = 200)
  public void aBoardTheDiskRefusesIsNotConfirmed(GameTestHelper helper) throws IOException {
    World world = world(helper);
    // A file where the folder should be: nothing can be written.
    Files.write(world.boards.file().getParent(), new byte[] {1});
    ServerPlayer alex = world.join("alex");
    world.ask(alex, new LiveRequest.Create(4, List.of()), board());
    helper
        .startSequence()
        .thenWaitUntil(
            () ->
                helper.assertTrue(
                    !world.got(alex, LiveUpdate.Refused.class).isEmpty(), "the disk answers"))
        .thenExecute(
            () -> {
              LiveUpdate.Refused refused = world.last(alex, LiveUpdate.Refused.class);
              helper.assertTrue(
                  refused.number() == 4 && refused.why() == LiveRefusal.UNAVAILABLE,
                  "told no, was " + refused);
              helper.assertTrue(
                  world.got(alex, LiveUpdate.Created.class).isEmpty(), "never confirmed");
            })
        .thenSucceed();
  }

  /** Worlds that never share a board get no file. */
  @GameTest
  public void nothingIsWrittenWithoutLiveBoards(GameTestHelper helper) {
    World world = world(helper);
    world.ask(world.join("alex"), new LiveRequest.Hello());
    world.boards.worldSaved(true);
    helper.assertTrue(!Files.exists(world.boards.file()), "no file");
    helper.succeed();
  }

  @GameTest
  public void theBiggestMessagesFitTheirPayloads(GameTestHelper helper) {
    LiveRequestPayload biggest =
        new LiveRequestPayload(
            new byte[NotebookLimits.MAX_LIVE_MESSAGE_BYTES],
            new byte[NotebookLimits.MAX_LIVE_BOARD_BYTES]);
    helper.assertTrue(biggest.fits(), "it fits");
    RegistryFriendlyByteBuf buffer =
        new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
    LiveRequestPayload.CODEC.encode(buffer, biggest);
    helper.assertTrue(
        buffer.readableBytes() <= LiveRequestPayload.MAX_PACKET_BYTES, "within registerLarge");
    LiveRequestPayload back = LiveRequestPayload.CODEC.decode(buffer);
    buffer.release();
    helper.assertTrue(
        back.message().length == biggest.message().length
            && back.content().length == biggest.content().length,
        "read whole");
    helper.succeed();
  }
}
