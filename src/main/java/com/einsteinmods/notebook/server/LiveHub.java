package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Followed;
import com.einsteinmods.notebook.core.ItemRef;
import com.einsteinmods.notebook.core.JpegSize;
import com.einsteinmods.notebook.core.LiveCard;
import com.einsteinmods.notebook.core.LiveColumn;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveIds;
import com.einsteinmods.notebook.core.LiveJson;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveMessages;
import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.LiveRefusal;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Pin;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.ShareRateLimit;
import com.einsteinmods.notebook.core.StoredBoard;
import com.einsteinmods.notebook.core.StoredNotice;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;

/**
 * The one authority over the live boards of a server: who has them, who looks, who edits which
 * card, and every change, in one order for everyone. Plain Java (no game types); {@link LiveBoards}
 * joins it to the game. Nothing a client sends is trusted: every request is checked here for the
 * sender's permission, the card's editor, the limits and the pace.
 *
 * <p>Rules:
 *
 * <ul>
 *   <li>A change is applied by a member who may edit, unless it touches a card someone else is
 *       editing (replacing, moving or deleting it, or deleting its column). What a card says is
 *       replaced only by who is editing it, so nobody saves over anybody. The sender gets {@link
 *       LiveUpdate.Applied} or {@link LiveUpdate.Refused}; who else is looking gets {@link
 *       LiveUpdate.Changed}, with the same revision.
 *   <li>A player edits one card at a time and looks at one board at a time. Saving, deleting,
 *       cancelling, looking elsewhere, losing the permission and disconnecting end the edit. A save
 *       that is refused does not: the text is still in its editor, to be saved again.
 *   <li>A board becomes live once it is on disk ({@link Vault#store}): only then is its owner told
 *       ({@link LiveUpdate.Created}), who removes the private one. Going back, the board freezes,
 *       is sent to its owner ({@link LiveUpdate.Final}) and deleted only when the owner confirms it
 *       is saved. A connection lost on the way may leave the owner both, never none.
 *   <li>Whoever looks at a board sees who is on it and who else is looking ({@link
 *       LiveUpdate.Faces} on opening it and when its members change, {@link LiveUpdate.Looking}
 *       when someone opens or closes it). Invited players are not shown until they accept.
 *   <li>Whoever is given a card or a subtask by someone else is told ({@link LiveUpdate.Assigned}),
 *       if they are on the board and online; looking at it or not.
 *   <li>Whoever pinned a card or a place to their screen ({@link LiveRequest.Follow}) is told what
 *       it says now when it changes ({@link LiveUpdate.Item}), looking at its board or not, while
 *       they are on that board.
 *   <li>A picture is part of an album once its file is on disk ({@link Vault#storePhoto}); it is
 *       named and signed here, never by who sends it. Its file goes after the world is saved
 *       without it ({@link Vault#dropPhotos}).
 *   <li>An invitation lives in memory until it is accepted, taken back or its player leaves.
 * </ul>
 *
 * <p>Not thread-safe: server thread only. Cost: nothing between requests. Per change, one apply
 * (lists of the touched column copied), one encoding of the change shared by everyone looking, and
 * one message each. Per mouse moved (clients send ten per second at most and none when alone;
 * {@link #MAX_POINTS} is the limit), one message encoded and sent to each of the others. The whole
 * board is encoded only when someone opens it, the world saves after a change, or it nears its
 * largest size. While someone has something of the board pinned, each change also looks for those
 * few things in the board before and after it ({@link Pin#MAX} each), and sends one message per
 * thing that changed.
 */
public final class LiveHub {
  private static final byte[] NO_CONTENT = new byte[0];
  private static final String NOBODY = "";
  private static final int NO_NUMBER = 0;

  /** Changes and edits per player: far more than hands make, few enough to stop a flood. */
  static final int MAX_CHANGES = 100;

  /** Mouse positions per player: clients send ten per second; the rest are dropped. */
  static final int MAX_POINTS = 150;

  /** Boards opened per player: each may send half a megabyte. */
  static final int MAX_OPENINGS = 30;

  /** Times a player tells what they have pinned: one per click on a pin. */
  static final int MAX_FOLLOWS = 60;

  /** Boards made live per player and minute: each writes the save and reads it back. */
  static final int MAX_CREATIONS = 5;

  /** Invitations per player and minute. */
  static final int MAX_INVITATIONS = 30;

  /**
   * Saves per player and minute that tell people they were given something; the rest are silent.
   */
  static final int MAX_ASSIGNMENTS = 30;

  /** Pictures added per player and minute. */
  static final int MAX_NEW_PHOTOS = 20;

  /** Pictures asked for per player: a whole album scrolled past. */
  static final int MAX_PHOTO_READS = 250;

  /** Requests of any kind per player, before reading them: over it they are ignored. */
  static final int MAX_REQUESTS = 400;

  static final long WINDOW_MILLIS = 10_000L;
  static final long MINUTE_MILLIS = 60_000L;

  /** News kept for players who are away; the oldest go first. */
  static final int MAX_NOTICES = 500;

  /** Who sent a request. */
  public record Person(UUID id, String name) {}

  /** How the hub reaches players. */
  public interface Link {
    /** The name of a player who is online with Notebook, or null for anyone else. */
    @Nullable String onlineName(UUID player);

    /**
     * Sends a message ({@link LiveMessages}) and a board's content (empty for none). Only called
     * for players {@link #onlineName} knows.
     */
    void send(UUID player, byte[] message, byte[] content);
  }

  /** How the hub's boards are kept with the world. */
  public interface Vault {
    /** Something to save changed: goes with the world's next save. */
    void changed();

    /**
     * Writes everything now and calls {@code done} later, on this thread, with whether {@code
     * board} (an entry of {@link Saved#boards}) is really on disk.
     */
    void store(byte[] board, Consumer<Boolean> done);

    /** Writes a picture and calls {@code done} later, on this thread, with whether it could. */
    void storePhoto(String album, String photo, byte[] jpeg, Consumer<Boolean> done);

    /** Reads a picture and calls {@code done} later, on this thread; empty when it cannot. */
    void readPhoto(String album, String photo, Consumer<byte[]> done);

    /** Deletes pictures no longer in an album, once the save without them is on disk. */
    void dropPhotos(String album, List<String> photos);
  }

  /** What the world's save keeps, each entry as JSON. */
  public record Saved(List<byte[]> boards, List<byte[]> notices) {
    public static final Saved NOTHING = new Saved(List.of(), List.of());

    public Saved {
      boards = List.copyOf(boards);
      notices = List.copyOf(notices);
    }
  }

  /** The card a player is editing. */
  private record Editing(String board, String card) {}

  private record Guest(String name, LiveRole role) {}

  /** A live board with who is on it now. */
  private static final class Shared {
    private final String id;
    private final UUID ownerId;
    private String owner;
    private final Map<UUID, Guest> members = new LinkedHashMap<>();
    private final Map<UUID, Guest> invited = new LinkedHashMap<>();
    private final Set<UUID> viewers = new LinkedHashSet<>();
    private final Map<String, Person> editors = new HashMap<>();

    /** Who has something of this board pinned to their screen, and the ids of what. */
    private final Map<UUID, Set<String>> followers = new HashMap<>();

    private LiveContent content;
    private long revision;

    /** Never less than the encoded content's size; made exact when it passes the limit. */
    private int sizeBound;

    /** On disk and told to its owner. */
    private boolean ready;

    /** Pictures being written, not in the album yet. */
    private int arriving;

    /** Frozen while its owner takes it back. */
    private boolean stopping;

    private byte @Nullable [] contentJson;
    private byte @Nullable [] saved;

    private Shared(String id, UUID ownerId, String owner, LiveContent content, long revision) {
      this.id = id;
      this.ownerId = ownerId;
      this.owner = owner;
      this.content = content;
      this.revision = revision;
    }

    private byte[] contentJson() {
      byte[] json = contentJson;
      if (json == null) {
        json = LiveJson.write(content);
        contentJson = json;
        sizeBound = json.length;
      }
      return json;
    }

    private byte[] saved() {
      byte[] bytes = saved;
      if (bytes == null) {
        List<LiveUpdate.Member> list = new ArrayList<>(members.size());
        members.forEach(
            (player, guest) ->
                list.add(new LiveUpdate.Member(player, guest.name(), guest.role(), false)));
        bytes = new StoredBoard(id, ownerId, owner, list, revision, content).write();
        saved = bytes;
      }
      return bytes;
    }

    private @Nullable LiveRole role(UUID player) {
      if (player.equals(ownerId)) {
        return LiveRole.OWNER;
      }
      Guest member = members.get(player);
      return member == null ? null : member.role();
    }

    private LiveUpdate.Entry entry(LiveRole role) {
      return new LiveUpdate.Entry(
          id, content.title(), content.icon(), ownerId, owner, role, content.kind());
    }
  }

  private final Link link;
  private final Vault vault;
  private final ShareRateLimit requests;
  private final ShareRateLimit changes;
  private final ShareRateLimit openings;
  private final ShareRateLimit points;
  private final ShareRateLimit follows;
  private final ShareRateLimit creations;
  private final ShareRateLimit invitations;
  private final ShareRateLimit assignments;
  private final ShareRateLimit newPhotos;
  private final ShareRateLimit photoReads;
  private final Map<String, Shared> boards = new LinkedHashMap<>();
  private final Map<UUID, String> viewing = new HashMap<>();
  private final Map<UUID, Editing> editing = new HashMap<>();
  private final List<StoredNotice> notices = new ArrayList<>();

  /** Boards of the save that do not read: written back as they are, never lost. */
  private final List<byte[]> unreadable = new ArrayList<>();

  /**
   * @param clock a monotonic clock in milliseconds
   */
  public LiveHub(Saved saved, Link link, Vault vault, LongSupplier clock) {
    this.link = link;
    this.vault = vault;
    this.requests = new ShareRateLimit(MAX_REQUESTS, WINDOW_MILLIS, clock);
    this.changes = new ShareRateLimit(MAX_CHANGES, WINDOW_MILLIS, clock);
    this.points = new ShareRateLimit(MAX_POINTS, WINDOW_MILLIS, clock);
    this.openings = new ShareRateLimit(MAX_OPENINGS, WINDOW_MILLIS, clock);
    this.follows = new ShareRateLimit(MAX_FOLLOWS, WINDOW_MILLIS, clock);
    this.creations = new ShareRateLimit(MAX_CREATIONS, MINUTE_MILLIS, clock);
    this.invitations = new ShareRateLimit(MAX_INVITATIONS, MINUTE_MILLIS, clock);
    this.assignments = new ShareRateLimit(MAX_ASSIGNMENTS, MINUTE_MILLIS, clock);
    this.newPhotos = new ShareRateLimit(MAX_NEW_PHOTOS, MINUTE_MILLIS, clock);
    this.photoReads = new ShareRateLimit(MAX_PHOTO_READS, WINDOW_MILLIS, clock);
    for (byte[] bytes : saved.boards()) {
      Optional<StoredBoard> read = StoredBoard.read(bytes);
      if (read.isEmpty() || boards.containsKey(read.get().id())) {
        unreadable.add(bytes);
        continue;
      }
      StoredBoard stored = read.get();
      Shared board =
          new Shared(
              stored.id(), stored.ownerId(), stored.owner(), stored.content(), stored.revision());
      for (LiveUpdate.Member member : stored.members()) {
        board.members.put(member.player(), new Guest(member.name(), member.role()));
      }
      board.sizeBound = bytes.length;
      board.ready = true;
      boards.put(board.id, board);
    }
    for (byte[] bytes : saved.notices()) {
      StoredNotice.read(bytes).ifPresent(notices::add);
    }
  }

  /** Everything the world's save keeps, encoding only the boards that changed since last time. */
  public Saved save() {
    List<byte[]> list = new ArrayList<>(boards.size() + unreadable.size());
    for (Shared board : boards.values()) {
      list.add(board.saved());
    }
    list.addAll(unreadable);
    List<byte[]> news = new ArrayList<>(notices.size());
    for (StoredNotice notice : notices) {
      news.add(notice.write());
    }
    return new Saved(list, news);
  }

  /** How many boards of the save could not be read (they are kept as they are). */
  public int unreadableBoards() {
    return unreadable.size();
  }

  // ---------------------------------------------------------------------------------------------
  // Requests.

  /** Handles one message from a client; what does not read is ignored. */
  public void handle(Person from, byte[] message, byte[] content) {
    if (!requests.tryAcquire(from.id())) {
      return;
    }
    Optional<LiveRequest> request = LiveMessages.readRequest(message);
    if (request.isEmpty()) {
      return;
    }
    switch (request.get()) {
      case LiveRequest.Hello() -> hello(from);
      case LiveRequest.View(String board) -> view(from, board);
      case LiveRequest.Unview() -> stopViewing(from.id());
      case LiveRequest.Follow(List<ItemRef> items) -> follow(from.id(), items);
      case LiveRequest.Point(Pointer pointer) -> point(from.id(), pointer);
      case LiveRequest.Edit(String board, String card) -> edit(from, board, card);
      case LiveRequest.EndEdit(String board, String card) -> {
        if (new Editing(board, card).equals(editing.get(from.id()))) {
          endEdit(from.id());
        }
      }
      case LiveRequest.Change(String board, int number, BoardChange change) ->
          change(from, board, number, change);
      case LiveRequest.Create create -> create(from, create, content);
      case LiveRequest.AddPhoto add -> addPhoto(from, add, content);
      case LiveRequest.GetPhoto(String board, String photo) -> getPhoto(from.id(), board, photo);
      case LiveRequest.AskMembers(String board) -> {
        Shared owned = owned(from, board);
        if (owned != null) {
          sendMembers(owned);
        }
      }
      case LiveRequest.SetGuest(String board, LiveRequest.Guest guest) -> {
        Shared owned = owned(from, board);
        if (owned != null) {
          setGuest(from, owned, guest);
          sendMembers(owned);
        }
      }
      case LiveRequest.Remove(String board, UUID player) -> {
        Shared owned = owned(from, board);
        if (owned != null) {
          if (owned.invited.remove(player) == null && owned.members.containsKey(player)) {
            drop(owned, player, LiveUpdate.Reason.REMOVED);
            sendFaces(owned);
          }
          sendMembers(owned);
        }
      }
      case LiveRequest.Accept(String board) -> accept(from, board);
      case LiveRequest.Leave(String board) -> {
        Shared shared = boards.get(board);
        if (shared != null && shared.members.containsKey(from.id())) {
          drop(shared, from.id(), LiveUpdate.Reason.LEFT);
          sendFaces(shared);
          sendMembers(shared);
        }
      }
      case LiveRequest.Stop(String board) -> {
        Shared owned = owned(from, board);
        if (owned != null) {
          owned.stopping = true;
          send(from.id(), new LiveUpdate.Final(owned.id), owned.contentJson());
        }
      }
      case LiveRequest.StopDone(String board) -> {
        Shared owned = owned(from, board);
        if (owned != null && owned.stopping) {
          returned(owned);
        }
      }
      case LiveRequest.StopFailed(String board) -> {
        Shared owned = owned(from, board);
        if (owned != null) {
          owned.stopping = false;
        }
      }
    }
  }

  /** A player left the server: whatever they were editing, looking at or invited to is over. */
  public void disconnected(UUID player) {
    stopViewing(player);
    unfollow(player);
    for (Shared board : boards.values()) {
      if (board.invited.remove(player) != null) {
        sendMembers(board);
      }
      if (board.ownerId.equals(player)) {
        board.stopping = false;
      }
    }
  }

  private void hello(Person from) {
    // Said once per connection: nothing of an earlier one goes on, however it ended.
    stopViewing(from.id());
    unfollow(from.id());
    for (Shared board : boards.values()) {
      if (board.ownerId.equals(from.id())) {
        board.stopping = false;
      }
    }
    List<LiveUpdate.Entry> entries = new ArrayList<>();
    for (Shared board : boards.values()) {
      LiveRole role = board.role(from.id());
      if (role == null || !board.ready) {
        continue;
      }
      keepName(board, from, role);
      entries.add(board.entry(role));
    }
    send(from.id(), new LiveUpdate.Boards(entries));
    boolean told = false;
    for (StoredNotice notice : List.copyOf(notices)) {
      if (notice.player().equals(from.id())) {
        send(from.id(), notice.news());
        notices.remove(notice);
        told = true;
      }
    }
    if (told) {
      vault.changed();
    }
  }

  /** Players can change their name: the one shown is the last they came with. */
  private void keepName(Shared board, Person person, LiveRole role) {
    if (role == LiveRole.OWNER) {
      if (!board.owner.equals(person.name())) {
        board.owner = person.name();
        touched(board);
        sendFaces(board);
      }
    } else if (!board.members.get(person.id()).name().equals(person.name())) {
      board.members.put(person.id(), new Guest(person.name(), role));
      touched(board);
      sendFaces(board);
    }
  }

  private void view(Person from, String id) {
    if (!id.equals(viewing.get(from.id()))) {
      stopViewing(from.id());
    } // Else a client that missed a change asks for it all again: what it was editing goes on.
    Shared board = boards.get(id);
    LiveRole role = board == null ? null : board.role(from.id());
    if (board == null || role == null || !board.ready) {
      refuse(from, id, NO_NUMBER, LiveRefusal.GONE);
      return;
    }
    if (!openings.tryAcquire(from.id())) {
      refuse(from, id, NO_NUMBER, LiveRefusal.TOO_FAST);
      return;
    }
    viewing.put(from.id(), id);
    if (board.viewers.add(from.id())) {
      sendToOthers(board, from.id(), new LiveUpdate.Looking(id, from.id(), true));
    }
    send(from.id(), faces(board));
    Map<String, String> editors = new HashMap<>();
    board.editors.forEach(
        (card, person) -> {
          if (!person.id().equals(from.id())) {
            editors.put(card, person.name());
          }
        });
    send(from.id(), new LiveUpdate.Snapshot(id, board.revision, editors), board.contentJson());
  }

  /** What a player has pinned now, in place of what they said before. */
  private void follow(UUID player, List<ItemRef> items) {
    if (!follows.tryAcquire(player)) {
      return;
    }
    unfollow(player);
    send(player, new LiveUpdate.Following());
    for (ItemRef ref : items) {
      Shared board = boards.get(ref.board());
      boolean allowed = board != null && board.ready && board.role(player) != null;
      Followed now = allowed ? board.content.followed(ref.item()) : Followed.GONE;
      if (allowed && !now.gone()) {
        board.followers.computeIfAbsent(player, each -> new LinkedHashSet<>()).add(ref.item());
      }
      send(player, new LiveUpdate.Item(ref, now));
    }
  }

  private void unfollow(UUID player) {
    for (Shared board : boards.values()) {
      board.followers.remove(player);
    }
  }

  /** Tells whoever pinned something of this board that it is not as it was {@code before}. */
  private void tellFollowers(Shared board, LiveContent before) {
    for (Map.Entry<UUID, Set<String>> follower : board.followers.entrySet()) {
      for (String item : follower.getValue()) {
        Followed now = board.content.followed(item);
        if (!now.equals(before.followed(item))) {
          send(follower.getKey(), new LiveUpdate.Item(new ItemRef(board.id, item), now));
        }
      }
    }
  }

  /** Passes a mouse on to the others looking at the same board; nothing is kept. */
  private void point(UUID player, Pointer pointer) {
    String id = viewing.get(player);
    Shared board = id == null ? null : boards.get(id);
    if (board != null && board.viewers.size() > 1 && points.tryAcquire(player)) {
      sendToOthers(board, player, new LiveUpdate.Pointed(id, player, pointer));
    }
  }

  private void stopViewing(UUID player) {
    endEdit(player);
    String id = viewing.remove(player);
    Shared board = id == null ? null : boards.get(id);
    if (board != null && board.viewers.remove(player)) {
      sendToOthers(board, player, new LiveUpdate.Looking(id, player, false));
    }
  }

  private void edit(Person from, String id, String card) {
    if (new Editing(id, card).equals(editing.get(from.id()))) {
      send(from.id(), new LiveUpdate.EditGranted(id, card));
      return;
    }
    endEdit(from.id());
    Shared board = boards.get(id);
    LiveRefusal why = whyNotEditable(board, from.id());
    if (board == null || why != null) {
      refuse(from, id, NO_NUMBER, why == null ? LiveRefusal.GONE : why);
      return;
    }
    Person editor = board.editors.get(card);
    if (editor != null) {
      send(from.id(), new LiveUpdate.Refused(id, NO_NUMBER, LiveRefusal.LOCKED, editor.name()));
      return;
    }
    if (!board.viewers.contains(from.id()) || board.content.find(card) == null) {
      refuse(from, id, NO_NUMBER, LiveRefusal.GONE);
      return;
    }
    if (!changes.tryAcquire(from.id())) {
      refuse(from, id, NO_NUMBER, LiveRefusal.TOO_FAST);
      return;
    }
    board.editors.put(card, from);
    editing.put(from.id(), new Editing(id, card));
    send(from.id(), new LiveUpdate.EditGranted(id, card));
    sendToOthers(board, from.id(), new LiveUpdate.Editor(id, card, from.name()));
  }

  private void endEdit(UUID player) {
    Editing edit = editing.remove(player);
    Shared board = edit == null ? null : boards.get(edit.board());
    if (edit != null && board != null) {
      board.editors.remove(edit.card());
      sendToOthers(board, player, new LiveUpdate.Editor(board.id, edit.card(), NOBODY));
    }
  }

  /** Why {@code player} cannot change this board now, or null when they can. */
  private static @Nullable LiveRefusal whyNotEditable(@Nullable Shared board, UUID player) {
    LiveRole role = board == null ? null : board.role(player);
    if (board == null || role == null || !board.ready) {
      return LiveRefusal.GONE;
    }
    if (!role.canEdit()) {
      return LiveRefusal.NOT_ALLOWED;
    }
    return board.stopping ? LiveRefusal.STOPPING : null;
  }

  private void change(Person from, String id, int number, BoardChange change) {
    Shared board = boards.get(id);
    LiveRefusal why = whyNotEditable(board, from.id());
    if (why == null && !changes.tryAcquire(from.id())) {
      why = LiveRefusal.TOO_FAST;
    }
    if (board != null && why == null) {
      Person editor = otherEditor(board, from.id(), change);
      if (editor != null) {
        send(from.id(), new LiveUpdate.Refused(id, number, LiveRefusal.LOCKED, editor.name()));
        return;
      }
      if (change instanceof BoardChange.ReplaceCard(String card, var content, var place)
          && !new Editing(id, card).equals(editing.get(from.id()))) {
        why = LiveRefusal.NOT_ALLOWED;
      }
    }
    if (why == null && change instanceof BoardChange.AddPhoto) {
      why = LiveRefusal.INVALID; // Its picture never came: see addPhoto.
    }
    if (board != null && why == null) {
      LiveContent before = board.content;
      why = apply(board, from.id(), number, change);
      if (why == null) {
        tellAssigned(board, from, before, change);
        if (change instanceof BoardChange.DeletePhoto(String photo)) {
          vault.dropPhotos(id, List.of(photo));
        }
      }
    }
    if (why != null) {
      refuse(from, id, number, why);
    }
    // Saving closes the editor once taken; deleting, always.
    boolean closes = why == null || change instanceof BoardChange.DeleteCard;
    Editing edit = editing.get(from.id());
    if (closes
        && edit != null
        && edit.board().equals(id)
        && edit.card().equals(editedCard(change))) {
      endEdit(from.id());
    }
  }

  /** Tells whoever else this change gives a card or a subtask to. */
  private void tellAssigned(Shared board, Person from, LiveContent before, BoardChange change) {
    Card card;
    Card old;
    switch (change) {
      case BoardChange.AddCard add -> {
        card = add.content();
        old = null;
      }
      case BoardChange.ReplaceCard replace -> {
        card = replace.content();
        old = before.card(replace.card());
      }
      default -> {
        return;
      }
    }
    Set<UUID> given = card.newlyGiven(old);
    given.removeIf(player -> player.equals(from.id()) || board.role(player) == null);
    if (given.isEmpty() || !assignments.tryAcquire(from.id())) {
      return;
    }
    LiveUpdate news =
        new LiveUpdate.Assigned(
            board.id, board.content.title(), card.title(), from.id(), from.name());
    for (UUID player : given) {
      send(player, news);
    }
  }

  private static String editedCard(BoardChange change) {
    return switch (change) {
      case BoardChange.ReplaceCard replace -> replace.card();
      case BoardChange.DeleteCard delete -> delete.card();
      default -> LiveIds.NONE;
    };
  }

  /** Someone other than {@code player} editing a card this change touches, or null. */
  private static @Nullable Person otherEditor(Shared board, UUID player, BoardChange change) {
    if (board.editors.isEmpty()) {
      return null;
    }
    Person editor =
        switch (change) {
          case BoardChange.ReplaceCard replace -> board.editors.get(replace.card());
          case BoardChange.TickCard tick -> board.editors.get(tick.card());
          case BoardChange.TickSubtask tick -> board.editors.get(tick.card());
          case BoardChange.MoveCard move -> board.editors.get(move.card());
          case BoardChange.DeleteCard delete -> board.editors.get(delete.card());
          case BoardChange.DeleteColumn delete -> {
            int index = board.content.columnIndex(delete.column());
            if (index >= 0) {
              LiveColumn column = board.content.columns().get(index);
              for (LiveCard card : column.cards()) {
                Person each = board.editors.get(card.id());
                if (each != null && !each.id().equals(player)) {
                  yield each;
                }
              }
            }
            yield null;
          }
          default -> null;
        };
    return editor == null || editor.id().equals(player) ? null : editor;
  }

  /** Applies a change already allowed and tells everyone looking; the reason when it cannot. */
  private @Nullable LiveRefusal apply(Shared board, UUID from, int number, BoardChange change) {
    LiveContent next;
    switch (board.content.apply(change)) {
      case LiveContent.Outcome.Refused(LiveRefusal why) -> {
        return why;
      }
      case LiveContent.Outcome.Applied(LiveContent content) -> next = content;
    }
    byte[] message =
        LiveMessages.write(new LiveUpdate.Changed(board.id, board.revision + 1, change));
    LiveContent before = board.content;
    // The message holds everything the change adds, so the board grows by less than its size.
    int bound = board.sizeBound + message.length;
    byte[] json = null;
    if (bound > NotebookLimits.MAX_LIVE_BOARD_BYTES) {
      json = LiveJson.write(next);
      if (json.length > NotebookLimits.MAX_LIVE_BOARD_BYTES) {
        return LiveRefusal.TOO_BIG;
      }
      bound = json.length;
    }
    boolean renamed =
        !next.title().equals(board.content.title()) || !next.icon().equals(board.content.icon());
    board.content = next;
    board.revision++;
    board.sizeBound = bound;
    touched(board);
    board.contentJson = json;
    // Whoever makes any other change already shows it; a photo is only made here.
    boolean shown = !(change instanceof BoardChange.AddPhoto);
    if (shown) {
      send(from, new LiveUpdate.Applied(board.id, board.revision, number));
    }
    for (UUID viewer : board.viewers) {
      if (!shown || !viewer.equals(from)) {
        send(viewer, message, NO_CONTENT);
      }
    }
    tellFollowers(board, before);
    if (renamed) {
      sendEntry(board, board.ownerId, LiveRole.OWNER);
      board.members.forEach((player, guest) -> sendEntry(board, player, guest.role()));
    }
    return null;
  }

  // ---------------------------------------------------------------------------------------------
  // Albums.

  private void addPhoto(Person from, LiveRequest.AddPhoto add, byte[] jpeg) {
    Shared album = boards.get(add.board());
    LiveRefusal why = whyNotEditable(album, from.id());
    if (album != null && why == null) {
      why = whyNoPhoto(album, from.id(), jpeg);
    }
    if (album == null || why != null) {
      refuse(from, add.board(), add.number(), why == null ? LiveRefusal.GONE : why);
      return;
    }
    LivePhoto photo = new LivePhoto(LiveIds.newId(), from.id(), from.name(), add.taken());
    album.arriving++;
    vault.storePhoto(
        album.id,
        photo.id(),
        jpeg,
        stored -> {
          album.arriving--;
          photoStored(from, album, add.number(), photo, stored);
        });
  }

  private @Nullable LiveRefusal whyNoPhoto(Shared album, UUID player, byte[] jpeg) {
    if (jpeg.length > NotebookLimits.MAX_PHOTO_BYTES) {
      return LiveRefusal.TOO_BIG;
    }
    if (album.content.kind() != LiveKind.PHOTOS || !JpegSize.readable(jpeg)) {
      return LiveRefusal.INVALID;
    }
    int all = 0;
    for (Shared each : boards.values()) {
      all += each.content.photos().size() + each.arriving;
    }
    if (all >= NotebookLimits.MAX_PHOTOS_PER_SERVER
        || album.content.photos().size() + album.arriving >= NotebookLimits.MAX_PHOTOS_PER_ALBUM) {
      return LiveRefusal.FULL;
    }
    return newPhotos.tryAcquire(player) ? null : LiveRefusal.TOO_FAST;
  }

  /** Meanwhile the album may have gone, or its author may have been taken out of it. */
  private void photoStored(Person from, Shared album, int number, LivePhoto photo, boolean stored) {
    LiveRefusal why =
        stored ? whyNotEditable(boards.get(album.id), from.id()) : LiveRefusal.UNAVAILABLE;
    if (why == null) {
      why = apply(album, from.id(), number, new BoardChange.AddPhoto(photo));
    }
    if (why != null) {
      vault.dropPhotos(album.id, List.of(photo.id()));
      refuse(from, album.id, number, why);
      return;
    }
    String title = album.content.title();
    send(from.id(), new LiveUpdate.PhotoAdded(album.id, number, title, from.id(), from.name()));
    LiveUpdate news = new LiveUpdate.PhotoAdded(album.id, NO_NUMBER, title, from.id(), from.name());
    tellAway(album, from.id(), album.ownerId, news);
    for (UUID member : album.members.keySet()) {
      tellAway(album, from.id(), member, news);
    }
  }

  /** Tells someone on an album what whoever looks at it already sees. */
  private void tellAway(Shared album, UUID from, UUID player, LiveUpdate news) {
    if (!player.equals(from) && !album.viewers.contains(player)) {
      send(player, news);
    }
  }

  private void getPhoto(UUID player, String id, String photo) {
    Shared album = boards.get(id);
    if (album == null
        || !album.ready
        || album.role(player) == null
        || album.content.photoIndex(photo) < 0
        || !photoReads.tryAcquire(player)) {
      sendPhoto(player, id, photo, NO_CONTENT);
      return;
    }
    vault.readPhoto(id, photo, jpeg -> sendPhoto(player, id, photo, jpeg));
  }

  private void sendPhoto(UUID player, String album, String photo, byte[] jpeg) {
    send(player, new LiveUpdate.PhotoData(album, photo), jpeg);
  }

  // ---------------------------------------------------------------------------------------------
  // Owning and joining.

  private void create(Person from, LiveRequest.Create create, byte[] bytes) {
    if (!creations.tryAcquire(from.id())) {
      refuse(from, LiveIds.NONE, create.number(), LiveRefusal.TOO_FAST);
      return;
    }
    if (bytes.length > NotebookLimits.MAX_LIVE_BOARD_BYTES) {
      refuse(from, LiveIds.NONE, create.number(), LiveRefusal.TOO_BIG);
      return;
    }
    int owned = 0;
    for (Shared board : boards.values()) {
      if (board.ownerId.equals(from.id())) {
        owned++;
      }
    }
    if (owned >= NotebookLimits.MAX_LIVE_BOARDS_PER_OWNER
        || boards.size() + unreadable.size() >= NotebookLimits.MAX_LIVE_BOARDS) {
      refuse(from, LiveIds.NONE, create.number(), LiveRefusal.FULL);
      return;
    }
    Optional<LiveContent> content =
        create.kind() == LiveKind.BOARD
            ? LiveJson.readPrivate(bytes)
            : LiveJson.read(bytes)
                .filter(read -> read.kind() == create.kind() && read.photos().isEmpty());
    if (content.isEmpty()) {
      refuse(from, LiveIds.NONE, create.number(), LiveRefusal.INVALID);
      return;
    }
    Shared board = new Shared(LiveIds.newId(), from.id(), from.name(), content.get(), 0);
    // Written again it can be bigger (ids, default fields) than it came.
    if (board.contentJson().length > NotebookLimits.MAX_LIVE_BOARD_BYTES) {
      refuse(from, LiveIds.NONE, create.number(), LiveRefusal.TOO_BIG);
      return;
    }
    boards.put(board.id, board);
    vault.store(board.saved(), stored -> created(from, create, board, stored));
  }

  private void created(Person from, LiveRequest.Create create, Shared board, boolean stored) {
    if (!stored || link.onlineName(from.id()) == null) {
      // The owner still has the private board: nothing is lost, and nothing is left twice.
      boards.remove(board.id);
      vault.changed();
      refuse(from, LiveIds.NONE, create.number(), LiveRefusal.UNAVAILABLE);
      return;
    }
    board.ready = true;
    sendEntry(board, board.ownerId, LiveRole.OWNER);
    send(from.id(), new LiveUpdate.Created(create.number(), board.id));
    for (LiveRequest.Guest guest : create.guests()) {
      setGuest(from, board, guest);
    }
  }

  /** The board when {@code from} owns it; otherwise tells them no and answers null. */
  private @Nullable Shared owned(Person from, String id) {
    Shared board = boards.get(id);
    if (board == null || !board.ready || board.role(from.id()) == null) {
      refuse(from, id, NO_NUMBER, LiveRefusal.GONE);
      return null;
    }
    if (!board.ownerId.equals(from.id())) {
      refuse(from, id, NO_NUMBER, LiveRefusal.NOT_ALLOWED);
      return null;
    }
    return board;
  }

  /**
   * Its refusals name no board: they are about the invitation, and a client still opening the board
   * would take them for the board's.
   */
  private void setGuest(Person owner, Shared board, LiveRequest.Guest guest) {
    UUID player = guest.player();
    Guest member = board.members.get(player);
    if (member != null) {
      if (member.role() == guest.role()) {
        return;
      }
      board.members.put(player, new Guest(member.name(), guest.role()));
      touched(board);
      Editing edit = editing.get(player);
      if (!guest.role().canEdit() && edit != null && edit.board().equals(board.id)) {
        endEdit(player);
      }
      sendEntry(board, player, guest.role());
      return;
    }
    String name = link.onlineName(player);
    if (name == null || player.equals(board.ownerId)) {
      refuse(owner, LiveIds.NONE, NO_NUMBER, LiveRefusal.INVALID);
      return;
    }
    if (!board.invited.containsKey(player)
        && board.members.size() + board.invited.size() >= NotebookLimits.MAX_LIVE_MEMBERS) {
      refuse(owner, LiveIds.NONE, NO_NUMBER, LiveRefusal.FULL);
      return;
    }
    if (!invitations.tryAcquire(owner.id())) {
      refuse(owner, LiveIds.NONE, NO_NUMBER, LiveRefusal.TOO_FAST);
      return;
    }
    board.invited.put(player, new Guest(name, guest.role()));
    send(
        player,
        new LiveUpdate.Invited(
            board.id,
            board.content.title(),
            board.ownerId,
            board.owner,
            guest.role(),
            board.content.kind()));
  }

  private void accept(Person from, String id) {
    Shared board = boards.get(id);
    Guest invitation = board == null ? null : board.invited.get(from.id());
    if (board == null || invitation == null) {
      refuse(from, id, NO_NUMBER, LiveRefusal.GONE);
      return;
    }
    if (board.stopping) {
      refuse(from, id, NO_NUMBER, LiveRefusal.STOPPING);
      return;
    }
    board.invited.remove(from.id());
    board.members.put(from.id(), new Guest(from.name(), invitation.role()));
    touched(board);
    sendEntry(board, from.id(), invitation.role());
    sendMembers(board);
    sendFaces(board);
  }

  private void drop(Shared board, UUID player, LiveUpdate.Reason reason) {
    if (board.viewers.contains(player)) {
      stopViewing(player);
    }
    board.members.remove(player);
    board.followers.remove(player);
    touched(board);
    LiveUpdate.Unlisted news =
        new LiveUpdate.Unlisted(
            board.id, reason, board.content.title(), board.owner, board.content.kind());
    if (link.onlineName(player) != null) {
      send(player, news);
      return;
    }
    if (notices.size() == MAX_NOTICES) {
      notices.removeFirst();
    }
    notices.add(new StoredNotice(player, news));
  }

  /** The owner has the board back and saved: it is deleted here and leaves everyone's list. */
  private void returned(Shared board) {
    for (UUID player : List.copyOf(board.members.keySet())) {
      drop(board, player, LiveUpdate.Reason.STOPPED);
    }
    if (board.viewers.contains(board.ownerId)) {
      stopViewing(board.ownerId);
    }
    boards.remove(board.id);
    vault.changed();
    vault.dropPhotos(board.id, board.content.photos().stream().map(LivePhoto::id).toList());
    send(
        board.ownerId,
        new LiveUpdate.Unlisted(
            board.id,
            LiveUpdate.Reason.RETURNED,
            board.content.title(),
            board.owner,
            board.content.kind()));
  }

  // ---------------------------------------------------------------------------------------------
  // Sending.

  private void touched(Shared board) {
    board.saved = null;
    vault.changed();
  }

  private void refuse(Person to, String board, int number, LiveRefusal why) {
    send(to.id(), new LiveUpdate.Refused(board, number, why, NOBODY));
  }

  private void sendEntry(Shared board, UUID player, LiveRole role) {
    send(player, new LiveUpdate.Listed(board.entry(role)));
  }

  /** Tells the owner who is on the board (nothing when the owner is away). */
  private void sendMembers(Shared board) {
    List<LiveUpdate.Member> list = new ArrayList<>();
    board.members.forEach(
        (player, guest) ->
            list.add(new LiveUpdate.Member(player, guest.name(), guest.role(), false)));
    board.invited.forEach(
        (player, guest) ->
            list.add(new LiveUpdate.Member(player, guest.name(), guest.role(), true)));
    send(board.ownerId, new LiveUpdate.Members(board.id, list));
  }

  private static LiveUpdate.Faces faces(Shared board) {
    List<LiveUpdate.Face> list = new ArrayList<>(board.members.size() + 1);
    list.add(
        new LiveUpdate.Face(board.ownerId, board.owner, board.viewers.contains(board.ownerId)));
    board.members.forEach(
        (player, guest) ->
            list.add(new LiveUpdate.Face(player, guest.name(), board.viewers.contains(player))));
    return new LiveUpdate.Faces(board.id, list);
  }

  /** Tells everyone looking who is on the board. */
  private void sendFaces(Shared board) {
    if (board.viewers.isEmpty()) {
      return;
    }
    byte[] message = LiveMessages.write(faces(board));
    for (UUID viewer : board.viewers) {
      send(viewer, message, NO_CONTENT);
    }
  }

  private void sendToOthers(Shared board, UUID except, LiveUpdate update) {
    if (board.viewers.isEmpty()) {
      return;
    }
    byte[] message = LiveMessages.write(update);
    for (UUID viewer : board.viewers) {
      if (!viewer.equals(except)) {
        send(viewer, message, NO_CONTENT);
      }
    }
  }

  private void send(UUID player, LiveUpdate update) {
    send(player, update, NO_CONTENT);
  }

  private void send(UUID player, LiveUpdate update, byte[] content) {
    if (link.onlineName(player) != null) {
      link.send(player, LiveMessages.write(update), content);
    }
  }

  private void send(UUID player, byte[] message, byte[] content) {
    if (link.onlineName(player) != null) {
      link.send(player, message, content);
    }
  }
}
