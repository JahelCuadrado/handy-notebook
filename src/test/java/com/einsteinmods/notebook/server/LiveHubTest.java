package com.einsteinmods.notebook.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.Followed;
import com.einsteinmods.notebook.core.ItemRef;
import com.einsteinmods.notebook.core.JpegSizeTest;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveJson;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveMessages;
import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.LiveRefusal;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.SharedContent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class LiveHubTest {
  private static final LiveHub.Person ALEX = person(1, "Alex");
  private static final LiveHub.Person BEA = person(2, "Bea");
  private static final LiveHub.Person CARL = person(3, "Carl");
  private static final byte[] NOTHING = new byte[0];
  private static final Card TEXT = new Card("New", "", false);

  private record Sent(UUID to, LiveUpdate update, byte[] content) {}

  /** Players online, what was sent to them, and a disk that works (or not) when told to. */
  private static final class World implements LiveHub.Link, LiveHub.Vault {
    private final Map<UUID, String> online = new HashMap<>();
    private final List<Sent> sent = new ArrayList<>();
    private final List<Consumer<Boolean>> writes = new ArrayList<>();
    private final Map<String, byte[]> photos = new HashMap<>();
    private boolean slowDisk;

    /** Only counts what is sent, for measuring. */
    private boolean counting;

    private int counted;
    private long now;
    private LiveHub hub;

    private World() {
      for (LiveHub.Person person : List.of(ALEX, BEA, CARL)) {
        online.put(person.id(), person.name());
      }
      restart(LiveHub.Saved.NOTHING);
    }

    private void restart(LiveHub.Saved saved) {
      hub = new LiveHub(saved, this, this, () -> now);
    }

    @Override
    public @Nullable String onlineName(UUID player) {
      return online.get(player);
    }

    @Override
    public void send(UUID player, byte[] message, byte[] content) {
      if (counting) {
        counted++;
        return;
      }
      sent.add(new Sent(player, LiveMessages.readUpdate(message).orElseThrow(), content));
    }

    @Override
    public void changed() {}

    @Override
    public void store(byte[] board, Consumer<Boolean> done) {
      if (slowDisk) {
        writes.add(done);
      } else {
        done.accept(true);
      }
    }

    @Override
    public void storePhoto(String album, String photo, byte[] jpeg, Consumer<Boolean> done) {
      photos.put(photo, jpeg);
      if (slowDisk) {
        writes.add(done);
      } else {
        done.accept(true);
      }
    }

    @Override
    public void readPhoto(String album, String photo, Consumer<byte[]> done) {
      done.accept(photos.getOrDefault(photo, NOTHING));
    }

    @Override
    public void dropPhotos(String album, List<String> dropped) {
      dropped.forEach(photos::remove);
    }

    private void ask(LiveHub.Person from, LiveRequest request) {
      ask(from, request, NOTHING);
    }

    private void ask(LiveHub.Person from, LiveRequest request, byte[] content) {
      now += LiveHub.WINDOW_MILLIS / LiveHub.MAX_INVITATIONS;
      hub.handle(from, LiveMessages.write(request), content);
    }

    private <T extends LiveUpdate> List<T> got(LiveHub.Person who, Class<T> kind) {
      return sent.stream()
          .filter(each -> each.to().equals(who.id()) && kind.isInstance(each.update()))
          .map(each -> kind.cast(each.update()))
          .toList();
    }

    private <T extends LiveUpdate> T last(LiveHub.Person who, Class<T> kind) {
      return got(who, kind).getLast();
    }

    private LiveContent content(LiveHub.Person who) {
      ask(who, new LiveRequest.View(board()));
      return LiveJson.read(sent.getLast().content()).orElseThrow();
    }

    private String board() {
      return last(ALEX, LiveUpdate.Created.class).board();
    }

    private String card(int column, int index) {
      return content(ALEX).columns().get(column).cards().get(index).id();
    }

    private void leaves(LiveHub.Person who) {
      online.remove(who.id());
      hub.disconnected(who.id());
    }
  }

  private static LiveHub.Person person(long id, String name) {
    return new LiveHub.Person(new UUID(0, id), name);
  }

  private static byte[] board() {
    Column todo =
        new Column("To do", List.of(new Card("One", "", false), new Card("Two", "", false)));
    return SharedContent.board(new Board("Base", List.of(todo, Column.named("Done"))), List.of())
        .encode();
  }

  /** Alex's board with Bea (may edit) and Carl (may only look), everyone looking. */
  private static World shared() {
    World world = new World();
    world.ask(
        ALEX,
        new LiveRequest.Create(
            1,
            List.of(
                new LiveRequest.Guest(BEA.id(), LiveRole.EDIT),
                new LiveRequest.Guest(CARL.id(), LiveRole.VIEW))),
        board());
    for (LiveHub.Person guest : List.of(BEA, CARL)) {
      world.ask(guest, new LiveRequest.Accept(world.board()));
    }
    for (LiveHub.Person each : List.of(ALEX, BEA, CARL)) {
      world.ask(each, new LiveRequest.View(world.board()));
    }
    return world;
  }

  private static void change(World world, LiveHub.Person who, int number, BoardChange change) {
    world.ask(who, new LiveRequest.Change(world.board(), number, change));
  }

  private static LiveRefusal refused(World world, LiveHub.Person who, int number) {
    LiveUpdate.Refused refused = world.last(who, LiveUpdate.Refused.class);
    assertEquals(number, refused.number());
    return refused.why();
  }

  @Test
  void nothingShowsUpUntilTheInvitationIsAccepted() {
    World world = new World();
    world.ask(
        ALEX,
        new LiveRequest.Create(1, List.of(new LiveRequest.Guest(BEA.id(), LiveRole.EDIT))),
        board());
    LiveUpdate.Invited invited = world.last(BEA, LiveUpdate.Invited.class);
    assertEquals("Alex", invited.owner());
    assertEquals("Base", invited.title());
    assertEquals(List.of(), world.got(BEA, LiveUpdate.Listed.class));
    world.ask(BEA, new LiveRequest.View(world.board()));
    assertEquals(LiveRefusal.GONE, refused(world, BEA, 0));
    world.ask(BEA, new LiveRequest.Accept(world.board()));
    assertEquals(LiveRole.EDIT, world.last(BEA, LiveUpdate.Listed.class).entry().role());
    assertEquals(2, world.content(BEA).cardCount());
    world.ask(CARL, new LiveRequest.Accept(world.board()));
    assertEquals(LiveRefusal.GONE, refused(world, CARL, 0), "nobody invited Carl");
  }

  @Test
  void whoMayOnlyLookCannotChangeAnything() {
    World world = shared();
    LiveContent before = world.content(ALEX);
    String card = world.card(0, 0);
    String column = before.columns().getFirst().id();
    List<BoardChange> changes =
        List.of(
            new BoardChange.RenameBoard("Mine", ""),
            new BoardChange.AddColumn("k", "x"),
            new BoardChange.RenameColumn(column, "x"),
            new BoardChange.MoveColumn(column, ""),
            new BoardChange.DeleteColumn(column),
            new BoardChange.AddCard(column, "c", TEXT, null),
            new BoardChange.ReplaceCard(card, TEXT, null),
            new BoardChange.MoveCard(card, column, ""),
            new BoardChange.DeleteCard(card));
    int number = 10;
    for (BoardChange change : changes) {
      change(world, CARL, ++number, change);
      assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, number), change.toString());
    }
    world.ask(CARL, new LiveRequest.Edit(world.board(), card));
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, 0));
    assertEquals(before, world.content(ALEX));
    assertEquals(List.of(), world.got(BEA, LiveUpdate.Changed.class));
  }

  @Test
  void aChangeReachesEveryoneLookingWithTheSameRevision() {
    World world = shared();
    String one = world.card(0, 0);
    String two = world.card(0, 1);
    String done = world.content(ALEX).columns().get(1).id();
    change(world, ALEX, 1, new BoardChange.MoveCard(one, done, ""));
    change(world, BEA, 2, new BoardChange.MoveCard(two, done, one));
    assertEquals(
        new LiveUpdate.Applied(world.board(), 1, 1), world.last(ALEX, LiveUpdate.Applied.class));
    assertEquals(
        new LiveUpdate.Applied(world.board(), 2, 2), world.last(BEA, LiveUpdate.Applied.class));
    assertEquals(2, world.got(CARL, LiveUpdate.Changed.class).size());
    assertEquals(2, world.last(ALEX, LiveUpdate.Changed.class).revision());
    world.ask(CARL, new LiveRequest.Unview());
    change(world, ALEX, 3, new BoardChange.RenameBoard("Other", ""));
    assertEquals(2, world.got(CARL, LiveUpdate.Changed.class).size(), "Carl is not looking");
    assertEquals("Other", world.last(CARL, LiveUpdate.Listed.class).entry().title());
    assertEquals(world.content(ALEX), world.content(BEA));
  }

  @Test
  void onePersonEditsACardAtATime() {
    World world = shared();
    String card = world.card(0, 0);
    String column = world.content(ALEX).columns().getFirst().id();
    change(world, BEA, 1, new BoardChange.ReplaceCard(card, TEXT, null));
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, BEA, 1), "nobody saves without editing");

    world.ask(BEA, new LiveRequest.View(world.board()));
    world.ask(ALEX, new LiveRequest.Edit(world.board(), card));
    assertEquals(card, world.last(ALEX, LiveUpdate.EditGranted.class).card());
    assertEquals("Alex", world.last(BEA, LiveUpdate.Editor.class).who());
    world.ask(BEA, new LiveRequest.Edit(world.board(), card));
    LiveUpdate.Refused locked = world.last(BEA, LiveUpdate.Refused.class);
    assertEquals(LiveRefusal.LOCKED, locked.why());
    assertEquals("Alex", locked.who());
    int number = 1;
    for (BoardChange change :
        List.of(
            new BoardChange.ReplaceCard(card, TEXT, null),
            new BoardChange.MoveCard(card, column, ""),
            new BoardChange.DeleteCard(card),
            new BoardChange.TickCard(card, true),
            new BoardChange.TickSubtask(card, 0, "x", true),
            new BoardChange.DeleteColumn(column))) {
      change(world, BEA, ++number, change);
      assertEquals(LiveRefusal.LOCKED, refused(world, BEA, number), change.toString());
    }
    change(world, BEA, 9, new BoardChange.RenameColumn(column, "Still open"));
    assertEquals(9, world.last(BEA, LiveUpdate.Applied.class).number());

    change(world, ALEX, 10, new BoardChange.ReplaceCard(card, TEXT, null));
    assertEquals("", world.last(BEA, LiveUpdate.Editor.class).who(), "saving ends the edit");
    world.ask(BEA, new LiveRequest.Edit(world.board(), card));
    assertEquals(card, world.last(BEA, LiveUpdate.EditGranted.class).card());
  }

  @Test
  void ticksReachTheOthersWithoutOpeningTheCard() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(BEA, new LiveRequest.View(world.board()));
    change(world, BEA, 1, new BoardChange.TickCard(card, true));
    assertEquals(
        new BoardChange.TickCard(card, true), world.last(ALEX, LiveUpdate.Changed.class).change());
    assertTrue(world.content(ALEX).columns().getFirst().cards().getFirst().card().done());
    change(world, CARL, 1, new BoardChange.TickCard(card, false));
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, 1), "Carl may only look");
  }

  @Test
  void aNewIconReachesWhoIsNotLooking() {
    World world = shared();
    world.ask(BEA, new LiveRequest.Unview());
    change(world, ALEX, 1, new BoardChange.RenameBoard("Base", "minecraft:beacon"));
    assertEquals("minecraft:beacon", world.last(BEA, LiveUpdate.Listed.class).entry().icon());
  }

  @Test
  void anEditEndsWhenCancelledWhenLookingElsewhereAndOnDisconnect() {
    World world = shared();
    String card = world.card(0, 0);
    List<Consumer<World>> ends =
        List.of(
            each -> each.ask(BEA, new LiveRequest.EndEdit(each.board(), card)),
            each -> each.ask(BEA, new LiveRequest.Unview()),
            each ->
                each.ask(
                    ALEX,
                    new LiveRequest.SetGuest(
                        each.board(), new LiveRequest.Guest(BEA.id(), LiveRole.VIEW))),
            each -> each.leaves(BEA));
    for (Consumer<World> end : ends) {
      world.ask(
          ALEX,
          new LiveRequest.SetGuest(world.board(), new LiveRequest.Guest(BEA.id(), LiveRole.EDIT)));
      world.ask(BEA, new LiveRequest.View(world.board()));
      world.ask(BEA, new LiveRequest.Edit(world.board(), card));
      assertEquals("Bea", world.last(ALEX, LiveUpdate.Editor.class).who());
      end.accept(world);
      assertEquals("", world.last(ALEX, LiveUpdate.Editor.class).who());
    }
    world.ask(ALEX, new LiveRequest.Edit(world.board(), card));
    assertEquals(card, world.last(ALEX, LiveUpdate.EditGranted.class).card());
  }

  @Test
  void anEndSentLateNeverEndsAnotherEdit() {
    World world = shared();
    String one = world.card(0, 0);
    String two = world.card(0, 1);
    world.ask(ALEX, new LiveRequest.Edit(world.board(), one));
    world.ask(ALEX, new LiveRequest.Edit(world.board(), two));
    world.ask(ALEX, new LiveRequest.EndEdit(world.board(), one));
    world.ask(BEA, new LiveRequest.Edit(world.board(), two));
    assertEquals(LiveRefusal.LOCKED, refused(world, BEA, 0), "Alex still edits the second");
    change(world, ALEX, 1, new BoardChange.ReplaceCard(two, TEXT, null));
    assertEquals(1, world.last(ALEX, LiveUpdate.Applied.class).number());
  }

  @Test
  void askingTwiceForTheSameCardKeepsIt() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(ALEX, new LiveRequest.Edit(world.board(), card));
    int told = world.got(BEA, LiveUpdate.Editor.class).size();
    world.ask(ALEX, new LiveRequest.Edit(world.board(), card));
    assertEquals(2, world.got(ALEX, LiveUpdate.EditGranted.class).size());
    assertEquals(told, world.got(BEA, LiveUpdate.Editor.class).size(), "nothing new for Bea");
  }

  @Test
  void askingForTheWholeBoardAgainKeepsTheEdit() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(ALEX, new LiveRequest.Edit(world.board(), card));
    world.ask(ALEX, new LiveRequest.View(world.board()));
    assertEquals(
        Map.of(),
        world.last(ALEX, LiveUpdate.Snapshot.class).editors(),
        "one's own edit is not someone else's");
    world.ask(BEA, new LiveRequest.View(world.board()));
    assertEquals(Map.of(card, "Alex"), world.last(BEA, LiveUpdate.Snapshot.class).editors());
    change(world, ALEX, 1, new BoardChange.ReplaceCard(card, TEXT, null));
    assertEquals(1, world.last(ALEX, LiveUpdate.Applied.class).number());
  }

  @Test
  void aSaveNotTakenKeepsTheCardToTryAgain() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(BEA, new LiveRequest.Edit(world.board(), card));
    world.ask(ALEX, new LiveRequest.Stop(world.board()));
    change(world, BEA, 1, new BoardChange.ReplaceCard(card, TEXT, null));
    assertEquals(LiveRefusal.STOPPING, refused(world, BEA, 1));
    world.ask(ALEX, new LiveRequest.StopFailed(world.board()));
    change(world, BEA, 2, new BoardChange.ReplaceCard(card, TEXT, null));
    assertEquals(2, world.last(BEA, LiveUpdate.Applied.class).number());
  }

  @Test
  void aNewHelloStartsClean() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(ALEX, new LiveRequest.Edit(world.board(), card));
    world.ask(ALEX, new LiveRequest.Stop(world.board()));
    // The connection went through the configuration phase again: no goodbye was heard.
    world.ask(ALEX, new LiveRequest.Hello());
    assertEquals("", world.last(BEA, LiveUpdate.Editor.class).who());
    change(world, BEA, 1, new BoardChange.RenameBoard("Not frozen", ""));
    assertEquals(1, world.last(BEA, LiveUpdate.Applied.class).number());
  }

  @Test
  void anInvitationThatFailsIsNotAboutTheBoardLookedAt() {
    World world = new World();
    world.online.remove(BEA.id());
    world.ask(
        ALEX,
        new LiveRequest.Create(1, List.of(new LiveRequest.Guest(BEA.id(), LiveRole.EDIT))),
        board());
    LiveUpdate.Refused refused = world.last(ALEX, LiveUpdate.Refused.class);
    assertEquals(LiveRefusal.INVALID, refused.why());
    assertEquals("", refused.board(), "or the client takes it for a board that did not open");
  }

  @Test
  void onlyTheOwnerManagesTheBoard() {
    World world = shared();
    String id = world.board();
    List<LiveRequest> requests =
        List.of(
            new LiveRequest.AskMembers(id),
            new LiveRequest.SetGuest(id, new LiveRequest.Guest(CARL.id(), LiveRole.EDIT)),
            new LiveRequest.Remove(id, CARL.id()),
            new LiveRequest.Stop(id),
            new LiveRequest.StopDone(id));
    for (LiveRequest request : requests) {
      world.ask(BEA, request);
      assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, BEA, 0), request.toString());
    }
    assertEquals(List.of(), world.got(BEA, LiveUpdate.Members.class));
    assertEquals(List.of(), world.got(CARL, LiveUpdate.Unlisted.class));
    world.ask(ALEX, new LiveRequest.AskMembers(id));
    assertEquals(
        List.of(
            new LiveUpdate.Member(BEA.id(), "Bea", LiveRole.EDIT, false),
            new LiveUpdate.Member(CARL.id(), "Carl", LiveRole.VIEW, false)),
        world.last(ALEX, LiveUpdate.Members.class).members());
  }

  @Test
  void aRemovedPlayerLosesTheBoardAndIsToldEvenIfAway() {
    World world = shared();
    world.ask(ALEX, new LiveRequest.Remove(world.board(), BEA.id()));
    assertEquals(LiveUpdate.Reason.REMOVED, world.last(BEA, LiveUpdate.Unlisted.class).reason());
    change(world, BEA, 5, new BoardChange.RenameBoard("Still here", ""));
    assertEquals(LiveRefusal.GONE, refused(world, BEA, 5));

    world.leaves(CARL);
    world.ask(ALEX, new LiveRequest.Remove(world.board(), CARL.id()));
    assertEquals(List.of(), world.got(CARL, LiveUpdate.Unlisted.class));
    world.restart(world.hub.save());
    world.online.put(CARL.id(), "Carl");
    world.ask(CARL, new LiveRequest.Hello());
    assertEquals(List.of(), world.last(CARL, LiveUpdate.Boards.class).entries());
    assertEquals("Base", world.last(CARL, LiveUpdate.Unlisted.class).title());
    world.ask(CARL, new LiveRequest.Hello());
    assertEquals(1, world.got(CARL, LiveUpdate.Unlisted.class).size(), "told once");
  }

  @Test
  void leavingTellsTheOwner() {
    World world = shared();
    world.ask(BEA, new LiveRequest.Leave(world.board()));
    assertEquals(LiveUpdate.Reason.LEFT, world.last(BEA, LiveUpdate.Unlisted.class).reason());
    assertEquals(1, world.last(ALEX, LiveUpdate.Members.class).members().size());
    world.ask(ALEX, new LiveRequest.Leave(world.board()));
    assertEquals(2, world.content(ALEX).cardCount(), "the owner cannot leave");
  }

  @Test
  void friendsGoOnWithoutTheOwnerAndAfterARestart() {
    World world = shared();
    String id = world.board();
    world.leaves(ALEX);
    change(world, BEA, 1, new BoardChange.RenameBoard("By Bea", ""));
    LiveHub.Saved saved = world.hub.save();
    world.restart(saved);
    world.ask(BEA, new LiveRequest.Hello());
    assertEquals(
        List.of(new LiveUpdate.Entry(id, "By Bea", "", ALEX.id(), "Alex", LiveRole.EDIT)),
        world.last(BEA, LiveUpdate.Boards.class).entries());
    world.ask(CARL, new LiveRequest.Hello());
    assertEquals(
        LiveRole.VIEW, world.last(CARL, LiveUpdate.Boards.class).entries().getFirst().role());
    world.ask(BEA, new LiveRequest.View(id));
    assertEquals(1, world.last(BEA, LiveUpdate.Snapshot.class).revision());
  }

  @Test
  void stoppingFreezesTheBoardUntilTheOwnerHasIt() {
    World world = shared();
    String id = world.board();
    change(world, BEA, 1, new BoardChange.RenameBoard("Latest", ""));
    world.ask(ALEX, new LiveRequest.StopDone(id));
    assertEquals(List.of(), world.got(ALEX, LiveUpdate.Unlisted.class), "not asked to stop yet");

    world.ask(ALEX, new LiveRequest.Stop(id));
    assertEquals(new LiveUpdate.Final(id), world.sent.getLast().update());
    assertEquals("Latest", LiveJson.read(world.sent.getLast().content()).orElseThrow().title());
    change(world, BEA, 2, new BoardChange.RenameBoard("Too late", ""));
    assertEquals(LiveRefusal.STOPPING, refused(world, BEA, 2));

    world.ask(ALEX, new LiveRequest.StopFailed(id));
    change(world, BEA, 3, new BoardChange.RenameBoard("Again", ""));
    assertEquals(3, world.last(BEA, LiveUpdate.Applied.class).number());

    world.ask(ALEX, new LiveRequest.Stop(id));
    world.leaves(ALEX);
    change(world, BEA, 4, new BoardChange.RenameBoard("Owner cut off", ""));
    assertEquals(4, world.last(BEA, LiveUpdate.Applied.class).number(), "it stays shared");

    world.online.put(ALEX.id(), "Alex");
    world.ask(ALEX, new LiveRequest.Stop(id));
    world.ask(ALEX, new LiveRequest.StopDone(id));
    assertEquals(LiveUpdate.Reason.RETURNED, world.last(ALEX, LiveUpdate.Unlisted.class).reason());
    for (LiveHub.Person guest : List.of(BEA, CARL)) {
      assertEquals(
          LiveUpdate.Reason.STOPPED, world.last(guest, LiveUpdate.Unlisted.class).reason());
    }
    assertEquals(List.of(), world.hub.save().boards());
  }

  @Test
  void aBoardIsLiveOnlyOnceItIsOnDisk() {
    World world = new World();
    world.slowDisk = true;
    LiveRequest.Create create =
        new LiveRequest.Create(7, List.of(new LiveRequest.Guest(BEA.id(), LiveRole.EDIT)));
    world.ask(ALEX, create, board());
    assertEquals(List.of(), world.sent, "nobody is told before it is saved");
    world.writes.removeFirst().accept(true);
    assertEquals(7, world.last(ALEX, LiveUpdate.Created.class).number());
    assertEquals(1, world.got(BEA, LiveUpdate.Invited.class).size());

    world.ask(ALEX, create, board());
    world.writes.removeFirst().accept(false);
    assertEquals(LiveRefusal.UNAVAILABLE, refused(world, ALEX, 7));
    assertEquals(1, world.hub.save().boards().size(), "the one not saved is dropped");

    world.ask(ALEX, create, board());
    world.leaves(ALEX);
    world.writes.removeFirst().accept(true);
    assertEquals(
        1, world.hub.save().boards().size(), "its owner never knew and kept the private one");
  }

  @Test
  void limitsHold() {
    World world = new World();
    world.ask(ALEX, new LiveRequest.Create(1, List.of()), new byte[] {'{'});
    assertEquals(LiveRefusal.INVALID, refused(world, ALEX, 1));
    world.ask(
        ALEX,
        new LiveRequest.Create(2, List.of()),
        new byte[NotebookLimits.MAX_LIVE_BOARD_BYTES + 1]);
    assertEquals(LiveRefusal.TOO_BIG, refused(world, ALEX, 2));
    for (int number = 0; number < NotebookLimits.MAX_LIVE_BOARDS_PER_OWNER; number++) {
      world.now += LiveHub.MINUTE_MILLIS;
      world.ask(ALEX, new LiveRequest.Create(10 + number, List.of()), board());
    }
    world.now += LiveHub.MINUTE_MILLIS;
    world.ask(ALEX, new LiveRequest.Create(3, List.of()), board());
    assertEquals(LiveRefusal.FULL, refused(world, ALEX, 3));
  }

  @Test
  void aBoardStopsGrowingAtItsLargestSizeButStillShrinks() {
    World world = shared();
    String column = world.content(ALEX).columns().getFirst().id();
    Card big = new Card("Big", "\u4e2d".repeat(NotebookLimits.MAX_TEXT_LENGTH), false);
    int number = 0;
    while (world.got(BEA, LiveUpdate.Refused.class).isEmpty()) {
      number++;
      change(world, BEA, number, new BoardChange.AddCard(column, "big" + number, big, null));
    }
    assertEquals(LiveRefusal.TOO_BIG, refused(world, BEA, number));
    world.ask(BEA, new LiveRequest.View(world.board()));
    int size = world.sent.getLast().content().length;
    assertTrue(size <= NotebookLimits.MAX_LIVE_BOARD_BYTES, "was " + size);
    assertTrue(size > NotebookLimits.MAX_LIVE_BOARD_BYTES - 7000, "was " + size);
    change(world, BEA, 999, new BoardChange.DeleteCard("big1"));
    assertEquals(999, world.last(BEA, LiveUpdate.Applied.class).number());
    change(world, BEA, 1000, new BoardChange.AddCard(column, "again", big, null));
    assertEquals(1000, world.last(BEA, LiveUpdate.Applied.class).number());
  }

  @Test
  void aFloodIsHeldBack() {
    World world = shared();
    for (int number = 0; number <= LiveHub.MAX_CHANGES; number++) {
      world.hub.handle(
          BEA,
          LiveMessages.write(
              new LiveRequest.Change(world.board(), number, new BoardChange.RenameBoard("x", ""))),
          NOTHING);
    }
    assertEquals(LiveRefusal.TOO_FAST, refused(world, BEA, LiveHub.MAX_CHANGES));
  }

  @Test
  void anInvitationEndsWhenItsPlayerLeavesOrItIsTakenBack() {
    World world = new World();
    world.ask(
        ALEX,
        new LiveRequest.Create(1, List.of(new LiveRequest.Guest(BEA.id(), LiveRole.EDIT))),
        board());
    world.leaves(BEA);
    assertEquals(List.of(), world.last(ALEX, LiveUpdate.Members.class).members());
    world.online.put(BEA.id(), "Bea");
    world.ask(BEA, new LiveRequest.Accept(world.board()));
    assertEquals(LiveRefusal.GONE, refused(world, BEA, 0));
    world.ask(
        ALEX,
        new LiveRequest.SetGuest(world.board(), new LiveRequest.Guest(BEA.id(), LiveRole.VIEW)));
    assertTrue(world.last(ALEX, LiveUpdate.Members.class).members().getFirst().invited());
    world.ask(ALEX, new LiveRequest.Remove(world.board(), BEA.id()));
    world.ask(BEA, new LiveRequest.Accept(world.board()));
    assertEquals(LiveRefusal.GONE, refused(world, BEA, 0));
  }

  @Test
  void aBoardThatDoesNotReadIsKeptAsItIs() {
    byte[] damaged = {'{', '"'};
    World world = shared();
    List<byte[]> boards = new ArrayList<>(world.hub.save().boards());
    boards.add(damaged);
    world.restart(new LiveHub.Saved(boards, List.of()));
    assertEquals(1, world.hub.unreadableBoards());
    assertEquals(2, world.hub.save().boards().size());
    assertArrayEquals(damaged, world.hub.save().boards().getLast());
    assertFalse(Arrays.equals(damaged, world.hub.save().boards().getFirst()));
  }

  @Test
  void aSharedListLivesLikeABoardAndSurvivesARestart() {
    World world = new World();
    Place farm = new Place("farm", "Farm", 1, 2, 3, Place.OVERWORLD, "", null);
    Place base = new Place("base", "Base", 4, 5, 6, Place.NETHER, "", null);
    world.ask(
        ALEX,
        new LiveRequest.Create(
            1,
            List.of(
                new LiveRequest.Guest(BEA.id(), LiveRole.EDIT),
                new LiveRequest.Guest(CARL.id(), LiveRole.VIEW)),
            LiveKind.PLACES),
        LiveJson.write(LiveContent.ofPlaces("Farms", "", List.of())));
    String id = world.board();
    assertEquals(LiveKind.PLACES, world.last(BEA, LiveUpdate.Invited.class).kind());
    for (LiveHub.Person guest : List.of(BEA, CARL)) {
      world.ask(guest, new LiveRequest.Accept(id));
      world.ask(guest, new LiveRequest.View(id));
    }
    world.ask(ALEX, new LiveRequest.View(id));

    change(world, BEA, 1, new BoardChange.AddPlaces(List.of(farm, base)));
    assertEquals(
        new BoardChange.AddPlaces(List.of(farm, base)),
        world.last(ALEX, LiveUpdate.Changed.class).change());
    change(world, CARL, 1, new BoardChange.DeletePlace("farm"));
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, 1));
    change(world, ALEX, 2, new BoardChange.DeletePlace("farm"));
    change(world, BEA, 2, new BoardChange.ReplacePlace(farm));
    assertEquals(LiveRefusal.GONE, refused(world, BEA, 2));

    world.restart(world.hub.save());
    world.ask(BEA, new LiveRequest.Hello());
    LiveUpdate.Entry entry = world.last(BEA, LiveUpdate.Boards.class).entries().getFirst();
    assertEquals(LiveKind.PLACES, entry.kind());
    assertEquals(List.of(base), world.content(BEA).places());

    world.ask(BEA, new LiveRequest.Leave(id));
    assertEquals(LiveKind.PLACES, world.last(BEA, LiveUpdate.Unlisted.class).kind());
  }

  /** Alex's empty album with Bea (may edit) and Carl (may only look); only Alex is looking. */
  private static World album() {
    World world = new World();
    world.ask(
        ALEX,
        new LiveRequest.Create(
            1,
            List.of(
                new LiveRequest.Guest(BEA.id(), LiveRole.EDIT),
                new LiveRequest.Guest(CARL.id(), LiveRole.VIEW)),
            LiveKind.PHOTOS),
        LiveJson.write(LiveContent.ofPhotos("Trip", "", List.of())));
    for (LiveHub.Person guest : List.of(BEA, CARL)) {
      world.ask(guest, new LiveRequest.Accept(world.board()));
    }
    world.ask(ALEX, new LiveRequest.View(world.board()));
    return world;
  }

  private static void addPhoto(World world, LiveHub.Person who, int number, byte[] jpeg) {
    world.ask(who, new LiveRequest.AddPhoto(world.board(), number, 1_000), jpeg);
  }

  @Test
  void aPhotoReachesEveryoneSignedByWhoSentIt() {
    World world = album();
    byte[] jpeg = JpegSizeTest.jpeg(1280, 720);
    addPhoto(world, BEA, 5, jpeg);

    LiveUpdate.Changed seen = world.last(ALEX, LiveUpdate.Changed.class);
    LivePhoto photo = ((BoardChange.AddPhoto) seen.change()).photo();
    assertEquals(new LivePhoto(photo.id(), BEA.id(), "Bea", 1_000), photo);
    assertEquals(5, world.last(BEA, LiveUpdate.PhotoAdded.class).number());
    assertEquals(0, world.last(CARL, LiveUpdate.PhotoAdded.class).number(), "Carl is told");
    assertEquals(List.of(), world.got(ALEX, LiveUpdate.PhotoAdded.class), "Alex already sees it");

    world.ask(CARL, new LiveRequest.GetPhoto(world.board(), photo.id()));
    assertEquals(photo.id(), ((LiveUpdate.PhotoData) world.sent.getLast().update()).photo());
    assertArrayEquals(jpeg, world.sent.getLast().content());

    world.restart(world.hub.save());
    assertEquals(List.of(photo), world.content(ALEX).photos(), "it is in the world's save");
  }

  @Test
  void whoAddsAPhotoWhileLookingSeesItLikeTheOthers() {
    World world = album();
    addPhoto(world, ALEX, 5, JpegSizeTest.jpeg(10, 10));
    assertEquals(1, world.got(ALEX, LiveUpdate.Changed.class).size());
    assertEquals(List.of(), world.got(ALEX, LiveUpdate.Applied.class));
  }

  @Test
  void onlyWhoMayEditAddsRealPictures() {
    World world = album();
    byte[] jpeg = JpegSizeTest.jpeg(1280, 720);
    addPhoto(world, CARL, 1, jpeg);
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, 1));
    addPhoto(world, BEA, 2, new byte[] {1, 2, 3});
    assertEquals(LiveRefusal.INVALID, refused(world, BEA, 2));
    addPhoto(world, BEA, 3, JpegSizeTest.jpeg(60_000, 60_000));
    assertEquals(LiveRefusal.INVALID, refused(world, BEA, 3));
    addPhoto(world, BEA, 4, Arrays.copyOf(jpeg, NotebookLimits.MAX_PHOTO_BYTES + 1));
    assertEquals(LiveRefusal.TOO_BIG, refused(world, BEA, 4));
    // Naming a picture that never came, or as someone else, is not possible.
    change(world, BEA, 5, new BoardChange.AddPhoto(new LivePhoto("x", ALEX.id(), "Alex", 1)));
    assertEquals(LiveRefusal.INVALID, refused(world, BEA, 5));
    assertEquals(Map.of(), world.photos);
    assertEquals(List.of(), world.content(ALEX).photos());

    World boards = shared();
    addPhoto(boards, ALEX, 6, jpeg);
    assertEquals(LiveRefusal.INVALID, refused(boards, ALEX, 6), "a board takes no photos");
  }

  @Test
  void aStrangerGetsNoPicture() {
    World world = album();
    addPhoto(world, BEA, 1, JpegSizeTest.jpeg(10, 10));
    String photo = world.content(ALEX).photos().getFirst().id();
    world.ask(ALEX, new LiveRequest.Remove(world.board(), CARL.id()));
    world.ask(CARL, new LiveRequest.GetPhoto(world.board(), photo));
    assertEquals(0, world.sent.getLast().content().length, "answered, with nothing");
  }

  @Test
  void deletedAndReturnedPicturesLeaveTheDisk() {
    World world = album();
    addPhoto(world, BEA, 1, JpegSizeTest.jpeg(10, 10));
    addPhoto(world, BEA, 2, JpegSizeTest.jpeg(10, 10));
    String photo = world.content(ALEX).photos().getFirst().id();
    change(world, CARL, 3, new BoardChange.DeletePhoto(photo));
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, 3));
    assertEquals(2, world.photos.size());
    change(world, ALEX, 4, new BoardChange.DeletePhoto(photo));
    assertEquals(1, world.photos.size());
    String album = world.board();
    world.ask(ALEX, new LiveRequest.Stop(album));
    world.ask(ALEX, new LiveRequest.StopDone(album));
    assertEquals(Map.of(), world.photos);
  }

  @Test
  void aPhotoStillBeingWrittenCountsAndDoesNotOutliveItsPermission() {
    World world = album();
    world.slowDisk = true;
    addPhoto(world, BEA, 1, JpegSizeTest.jpeg(10, 10));
    addPhoto(world, BEA, 2, JpegSizeTest.jpeg(10, 10));
    assertEquals(List.of(), world.content(ALEX).photos(), "not before it is on disk");
    world.writes.get(0).accept(false);
    assertEquals(LiveRefusal.UNAVAILABLE, refused(world, BEA, 1));
    world.ask(ALEX, new LiveRequest.Remove(world.board(), BEA.id()));
    world.writes.get(1).accept(true);
    assertEquals(LiveRefusal.GONE, refused(world, BEA, 2));
    assertEquals(Map.of(), world.photos);
  }

  @Test
  void anAlbumStartsEmpty() {
    World world = new World();
    LivePhoto forged = new LivePhoto("x", BEA.id(), "Bea", 1);
    world.ask(
        ALEX,
        new LiveRequest.Create(1, List.of(), LiveKind.PHOTOS),
        LiveJson.write(LiveContent.ofPhotos("Trip", "", List.of(forged))));
    assertEquals(LiveRefusal.INVALID, refused(world, ALEX, 1));
  }

  @Test
  void whatIsSentMustBeOfTheKindAskedFor() {
    World world = new World();
    world.ask(ALEX, new LiveRequest.Create(1, List.of(), LiveKind.PLACES), board());
    assertEquals(LiveRefusal.INVALID, refused(world, ALEX, 1));
    assertEquals(List.of(), world.got(ALEX, LiveUpdate.Created.class));
  }

  private static LiveUpdate.Face face(LiveHub.Person who, boolean looking) {
    return new LiveUpdate.Face(who.id(), who.name(), looking);
  }

  private static List<LiveUpdate.Face> faces(World world, LiveHub.Person who) {
    return world.last(who, LiveUpdate.Faces.class).faces();
  }

  @Test
  void whoOpensABoardSeesWhoElseIsLooking() {
    World world = shared();
    assertEquals(
        List.of(face(ALEX, true), face(BEA, true), face(CARL, true)),
        faces(world, CARL),
        "the last to open it");
    assertEquals(
        List.of(face(ALEX, true), face(BEA, false), face(CARL, false)),
        faces(world, ALEX),
        "the first to open it");
    assertEquals(
        List.of(
            new LiveUpdate.Looking(world.board(), BEA.id(), true),
            new LiveUpdate.Looking(world.board(), CARL.id(), true)),
        world.got(ALEX, LiveUpdate.Looking.class));
  }

  @Test
  void closingLeavingForAnotherBoardAndDisconnectingAreTold() {
    World world = shared();
    LiveUpdate gone = new LiveUpdate.Looking(world.board(), BEA.id(), false);
    LiveUpdate back = new LiveUpdate.Looking(world.board(), BEA.id(), true);

    world.ask(BEA, new LiveRequest.Unview());
    assertEquals(gone, world.last(ALEX, LiveUpdate.Looking.class));
    world.ask(BEA, new LiveRequest.View(world.board()));
    assertEquals(back, world.last(ALEX, LiveUpdate.Looking.class));
    world.ask(BEA, new LiveRequest.View("elsewhere"));
    assertEquals(gone, world.last(ALEX, LiveUpdate.Looking.class));
    world.ask(BEA, new LiveRequest.View(world.board()));
    world.leaves(BEA);
    assertEquals(gone, world.last(ALEX, LiveUpdate.Looking.class));
    assertEquals(gone, world.last(CARL, LiveUpdate.Looking.class), "whoever may only look too");
  }

  @Test
  void askingForTheBoardAgainOrClosingItTwiceTellsNobody() {
    World world = shared();
    int before = world.got(ALEX, LiveUpdate.Looking.class).size();
    world.ask(BEA, new LiveRequest.View(world.board()));
    assertEquals(before, world.got(ALEX, LiveUpdate.Looking.class).size());
    world.ask(BEA, new LiveRequest.Unview());
    world.ask(BEA, new LiveRequest.Unview());
    assertEquals(before + 1, world.got(ALEX, LiveUpdate.Looking.class).size());
  }

  @Test
  void facesComeWithAcceptingAndGoWithBeingRemovedOrLeaving() {
    World world = new World();
    world.ask(
        ALEX,
        new LiveRequest.Create(1, List.of(new LiveRequest.Guest(BEA.id(), LiveRole.VIEW))),
        board());
    world.ask(ALEX, new LiveRequest.View(world.board()));
    assertEquals(List.of(face(ALEX, true)), faces(world, ALEX), "Bea is only invited");
    world.ask(BEA, new LiveRequest.Accept(world.board()));
    assertEquals(List.of(face(ALEX, true), face(BEA, false)), faces(world, ALEX));
    assertEquals(List.of(), world.got(BEA, LiveUpdate.Faces.class), "Bea has not opened it");

    world.ask(BEA, new LiveRequest.View(world.board()));
    world.ask(ALEX, new LiveRequest.Remove(world.board(), BEA.id()));
    assertEquals(List.of(face(ALEX, true)), faces(world, ALEX));
    assertEquals(
        List.of(face(ALEX, true), face(BEA, true)),
        faces(world, BEA),
        "whoever is out hears nothing more");

    world = shared();
    world.ask(CARL, new LiveRequest.Leave(world.board()));
    assertEquals(List.of(face(ALEX, true), face(BEA, true)), faces(world, BEA));
  }

  @Test
  void aNewNameReachesWhoIsLooking() {
    World world = shared();
    world.leaves(BEA);
    LiveHub.Person renamed = new LiveHub.Person(BEA.id(), "Beatriz");
    world.online.put(BEA.id(), renamed.name());
    world.ask(renamed, new LiveRequest.Hello());
    assertEquals(
        List.of(face(ALEX, true), face(renamed, false), face(CARL, true)), faces(world, ALEX));
  }

  private static final Pointer THERE = new Pointer("k", "c", false, 5, 6);

  @Test
  void aMouseReachesOnlyTheOthersLookingAtTheSameBoard() {
    World world = shared();
    world.ask(CARL, new LiveRequest.Point(THERE));
    LiveUpdate moved = new LiveUpdate.Pointed(world.board(), CARL.id(), THERE);
    assertEquals(List.of(moved), world.got(ALEX, LiveUpdate.Pointed.class), "view only shows too");
    assertEquals(List.of(moved), world.got(BEA, LiveUpdate.Pointed.class));
    assertEquals(List.of(), world.got(CARL, LiveUpdate.Pointed.class));

    world.ask(BEA, new LiveRequest.Unview());
    world.ask(BEA, new LiveRequest.Point(THERE));
    world.ask(CARL, new LiveRequest.Point(Pointer.AWAY));
    assertEquals(1, world.got(BEA, LiveUpdate.Pointed.class).size(), "not looking any more");
    assertEquals(2, world.got(ALEX, LiveUpdate.Pointed.class).size(), "nor heard");
  }

  @Test
  void aFloodOfMovesIsCut() {
    World world = shared();
    world.now += LiveHub.WINDOW_MILLIS;
    byte[] message = LiveMessages.write(new LiveRequest.Point(THERE));
    for (int move = 0; move < LiveHub.MAX_POINTS * 2; move++) {
      world.hub.handle(CARL, message, NOTHING);
    }
    assertEquals(LiveHub.MAX_POINTS, world.got(ALEX, LiveUpdate.Pointed.class).size());
  }

  /** What one mouse move costs the server with eight looking (shown, not checked). */
  @Test
  void measuresAMove() {
    int people = 8;
    int runs = 20_000;
    World world = new World();
    List<LiveRequest.Guest> guests = new ArrayList<>();
    List<LiveHub.Person> friends = new ArrayList<>();
    for (int index = 1; index < people; index++) {
      LiveHub.Person friend = person(100 + index, "Friend" + index);
      world.online.put(friend.id(), friend.name());
      friends.add(friend);
      guests.add(new LiveRequest.Guest(friend.id(), LiveRole.VIEW));
    }
    world.ask(ALEX, new LiveRequest.Create(1, guests), board());
    world.ask(ALEX, new LiveRequest.View(world.board()));
    for (LiveHub.Person friend : friends) {
      world.ask(friend, new LiveRequest.Accept(world.board()));
      world.ask(friend, new LiveRequest.View(world.board()));
    }
    byte[] message = LiveMessages.write(new LiveRequest.Point(THERE));
    world.sent.clear();
    world.counting = true;
    long start = 0;
    for (int run = -runs; run < runs; run++) {
      if (run == 0) {
        start = System.nanoTime();
      }
      world.now += 100;
      world.hub.handle(ALEX, message, NOTHING);
    }
    double micros = (System.nanoTime() - start) / 1e3 / runs;
    assertEquals(2 * runs * (people - 1), world.counted);
    System.out.printf("[notebook-measure] a mouse move to 7 others: %.1f µs%n", micros);
  }

  private static Card given(LiveHub.Person... people) {
    return new Card(
        "New",
        "",
        false,
        null,
        "",
        List.of(),
        "",
        Arrays.stream(people).map(LiveHub.Person::id).toList());
  }

  private static void replace(World world, LiveHub.Person who, String card, Card content) {
    world.ask(who, new LiveRequest.Edit(world.board(), card));
    change(world, who, 1, new BoardChange.ReplaceCard(card, content, null));
  }

  @Test
  void whoeverIsGivenACardByAnotherIsToldOnce() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(CARL, new LiveRequest.Unview());

    replace(world, BEA, card, given(BEA, CARL, ALEX));

    LiveUpdate.Assigned told =
        new LiveUpdate.Assigned(world.board(), "Base", "New", BEA.id(), "Bea");
    assertEquals(List.of(told), world.got(CARL, LiveUpdate.Assigned.class), "not looking at it");
    assertEquals(List.of(told), world.got(ALEX, LiveUpdate.Assigned.class));
    assertEquals(List.of(), world.got(BEA, LiveUpdate.Assigned.class), "not by herself");
    replace(world, BEA, card, given(CARL, ALEX));
    assertEquals(1, world.got(CARL, LiveUpdate.Assigned.class).size(), "already had it");
    String column = world.content(ALEX).columns().getFirst().id();
    change(world, ALEX, 2, new BoardChange.AddCard(column, "c", given(CARL), null));
    assertEquals("Alex", world.last(CARL, LiveUpdate.Assigned.class).who(), "a new card");
  }

  @Test
  void nobodyOutsideTheBoardIsToldAndNoOneWhoMayOnlyLookGivesAnything() {
    World world = shared();
    String card = world.card(0, 0);
    world.ask(ALEX, new LiveRequest.Remove(world.board(), BEA.id()));
    replace(world, ALEX, card, given(BEA));
    assertEquals(List.of(), world.got(BEA, LiveUpdate.Assigned.class));

    LiveContent before = world.content(ALEX);
    replace(world, CARL, card, given(ALEX));
    assertEquals(LiveRefusal.NOT_ALLOWED, refused(world, CARL, 1));
    assertEquals(List.of(), world.got(ALEX, LiveUpdate.Assigned.class));
    assertEquals(before, world.content(ALEX));
  }

  @Test
  void givingOverAndOverStopsTelling() {
    World world = shared();
    String card = world.card(0, 0);
    // The world's clock moves with every request: far less than a minute in all of these.
    for (int round = 0; round < LiveHub.MAX_ASSIGNMENTS + 5; round++) {
      replace(world, BEA, card, given(CARL));
      replace(world, BEA, card, given());
    }
    assertEquals(LiveHub.MAX_ASSIGNMENTS, world.got(CARL, LiveUpdate.Assigned.class).size());
  }

  // ---------------------------------------------------------------------------------------------
  // Pinned to the game screen.

  private static List<LiveUpdate.Item> items(World world, LiveHub.Person who) {
    return world.got(who, LiveUpdate.Item.class);
  }

  @Test
  void whoPinnedACardIsToldOfItsChangesWithoutLooking() {
    World world = shared();
    ItemRef one = new ItemRef(world.board(), world.card(0, 0));
    String two = world.card(0, 1);
    String done = world.content(ALEX).columns().get(1).id();
    world.ask(CARL, new LiveRequest.Unview());
    world.ask(CARL, new LiveRequest.Follow(List.of(one)));
    assertEquals(1, world.got(CARL, LiveUpdate.Following.class).size());
    assertEquals("One", items(world, CARL).getLast().now().card().title());

    change(world, BEA, 1, new BoardChange.TickCard(two, true));
    change(world, BEA, 2, new BoardChange.RenameBoard("Other", ""));
    change(world, BEA, 3, new BoardChange.MoveCard(one.item(), done, ""));
    assertEquals(1, items(world, CARL).size(), "nothing it says changed");

    change(world, BEA, 4, new BoardChange.TickCard(one.item(), true));
    assertEquals(2, items(world, CARL).size());
    assertTrue(items(world, CARL).getLast().now().card().done());
    assertTrue(items(world, ALEX).isEmpty(), "only who pinned it");

    change(world, BEA, 5, new BoardChange.DeleteCard(one.item()));
    assertEquals(new LiveUpdate.Item(one, Followed.GONE), items(world, CARL).getLast());
  }

  @Test
  void aPinnedPlaceAndTheOneOfAPinnedCardAreFollowed() {
    World world = new World();
    Place farm = new Place("farm", "Farm", 1, 2, 3, Place.OVERWORLD, "", null);
    world.ask(
        ALEX,
        new LiveRequest.Create(1, List.of(), LiveKind.PLACES),
        LiveJson.write(LiveContent.ofPlaces("Farms", "", List.of(farm))));
    ItemRef ref = new ItemRef(world.board(), "farm");
    world.ask(ALEX, new LiveRequest.Follow(List.of(ref)));
    assertEquals(new Followed(null, farm), items(world, ALEX).getLast().now());
    Place moved = new Place("farm", "Farm", 9, 2, 3, Place.OVERWORLD, "", null);
    change(world, ALEX, 2, new BoardChange.ReplacePlace(moved));
    assertEquals(new Followed(null, moved), items(world, ALEX).getLast().now());
  }

  @Test
  void nobodyFollowsABoardTheyAreNotOn() {
    World world = shared();
    ItemRef one = new ItemRef(world.board(), world.card(0, 0));
    world.ask(BEA, new LiveRequest.Follow(List.of(one)));
    world.ask(ALEX, new LiveRequest.Remove(world.board(), BEA.id()));
    change(world, ALEX, 1, new BoardChange.TickCard(one.item(), true));
    assertEquals(1, items(world, BEA).size(), "taken out: told nothing more");
    world.ask(BEA, new LiveRequest.Follow(List.of(one)));
    assertEquals(new LiveUpdate.Item(one, Followed.GONE), items(world, BEA).getLast());
    change(world, ALEX, 2, new BoardChange.TickCard(one.item(), false));
    assertEquals(2, items(world, BEA).size());
  }

  @Test
  void unpinningLeavingAndComingBackStopFollowing() {
    World world = shared();
    ItemRef one = new ItemRef(world.board(), world.card(0, 0));
    world.ask(BEA, new LiveRequest.Follow(List.of(one)));
    world.ask(BEA, new LiveRequest.Follow(List.of()));
    world.ask(CARL, new LiveRequest.Follow(List.of(one)));
    world.leaves(CARL);
    world.online.put(CARL.id(), CARL.name());
    world.ask(CARL, new LiveRequest.Hello());
    change(world, ALEX, 1, new BoardChange.TickCard(one.item(), true));
    assertEquals(1, items(world, BEA).size());
    assertEquals(1, items(world, CARL).size());
  }
}
