package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.LiveCard;
import com.einsteinmods.notebook.core.LiveColumn;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveIds;
import com.einsteinmods.notebook.core.LiveJson;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveMessages;
import com.einsteinmods.notebook.core.LiveRefusal;
import com.einsteinmods.notebook.core.LiveReplica;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.ToldPointer;
import com.einsteinmods.notebook.network.LiveRequestPayload;
import com.einsteinmods.notebook.network.LiveUpdatePayload;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/**
 * This player's end of the live boards: the ones they have (listed in the sidebar next to their
 * own, never written to the notebook file), the one they look at, and what they ask the server.
 *
 * <p>Nothing is ever lost on the way: a private board made live leaves the notebook only when the
 * server says it has it on disk ({@link LiveUpdate.Created}), and one that comes back is confirmed
 * only once it is saved in the notebook ({@link LiveUpdate.Final}).
 *
 * <p>Client thread only. What belongs to a connection is forgotten when the next one starts ({@link
 * #joined}), not on disconnect, which Fabric may announce on the network thread. Cost: nothing per
 * tick, and per frame only the check of {@link #shouldPoint} while a live board is shown; one
 * message per action (and per move of the mouse, ten per second at most, while others look), and
 * per message received one change applied and the open notebook laid out again (nothing is laid out
 * for someone's mouse).
 */
final class LiveClient {
  private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId();
  private static final String JOIN_COMMAND = "/handynotebook join ";
  private static final String REFUSED_KEY = "notebook.live.refused.";
  private static final String ROLE_KEY = "notebook.live.role.";
  private static final Component TITLE = Component.translatable("notebook.title");
  private static final byte[] NO_CONTENT = new byte[0];

  /** Invitations kept at once; the oldest is forgotten. */
  private static final int MAX_INVITATIONS = 20;

  /** An invitation and its number in the chat line's command. */
  private record Invitation(int number, LiveUpdate.Invited from) {}

  /**
   * What is on its way to be made live.
   *
   * @param board the private board it is made from, or null for a new list or album
   */
  private record Conversion(int number, LiveKind kind, String title, @Nullable Board board) {}

  private final NotebookStore store;
  private final AlbumClient albums;
  private final LivePins pins;
  private final List<LiveUpdate.Entry> entries = new ArrayList<>();
  private final List<Invitation> invitations = new ArrayList<>();
  private final Map<String, String> editors = new HashMap<>();

  /** Who was in the server's list of players when seen on a board: they keep their skin offline. */
  private final Map<UUID, PlayerInfo> known = new HashMap<>();

  /** Everyone else on the board looked at. */
  private List<LiveUpdate.Face> faces = List.of();

  /** Everyone on the board looked at. */
  private Team team = Team.NOBODY;

  private final LiveCursors cursors = new LiveCursors();

  /** This player's mouse, as the others know it. */
  private final ToldPointer mouse = new ToldPointer();

  /** What is chosen in each section, by its id; nothing where the notebook's own is. */
  private final Map<LiveKind, String> selected = new EnumMap<>(LiveKind.class);

  // The board looked at: empty for none; the replica is null until the server sends it.
  private String viewed = LiveIds.NONE;
  private @Nullable LiveReplica replica;

  // What the screen shows, set together ({@link #show}): the replica is ahead of it while stale.
  private @Nullable LiveContent shownContent;
  private @Nullable Board shownBoard;

  /** Whether the whole board was asked for again after missing a change. */
  private boolean askedAgain;

  // The card asked for, the one this player edits (empty for none) and its editor.
  private LiveBoard.@Nullable Request editRequest;
  private String editing = LiveIds.NONE;
  private @Nullable CardEditScreen editor;

  /** Cards sent to be saved on the board looked at, by the number of their change. */
  private final Map<Integer, BoardSource.SaveAnswer> saves = new HashMap<>();

  private @Nullable Conversion conversion;
  private String joining = LiveIds.NONE;

  /** The board asked back: only its first {@link LiveUpdate.Final} is taken, and no other. */
  private String takingBack = LiveIds.NONE;

  private String membersOf = LiveIds.NONE;
  private List<LiveUpdate.Member> members = List.of();
  private boolean greeted;
  private int nextNumber = 1;

  LiveClient(NotebookStore store, SettingsStore settings) {
    this.store = store;
    this.albums = new AlbumClient(this, settings);
    this.pins = new LivePins(this, store);
  }

  /** The pictures of the shared albums. */
  AlbumClient albums() {
    return albums;
  }

  /** The shared things pinned to the game screen. */
  LivePins pins() {
    return pins;
  }

  /** A number for something asked of the server, or for a chat button: never given twice. */
  int takeNumber() {
    return nextNumber++;
  }

  /** Whether the server keeps live boards this build understands. */
  static boolean available() {
    return ClientPlayNetworking.canSend(LiveRequestPayload.TYPE);
  }

  // ---------------------------------------------------------------------------------------------
  // Connection and screens.

  /** {@code ClientPlayConnectionEvents.JOIN}: forgets the last connection and says hello. */
  void joined() {
    entries.clear();
    invitations.clear();
    selected.clear();
    conversion = null;
    joining = LiveIds.NONE;
    takingBack = LiveIds.NONE;
    membersOf = LiveIds.NONE;
    members = List.of();
    greeted = false;
    known.clear();
    albums.joined();
    pins.joined();
    forgetView();
    greet();
  }

  /** Whether the server knows live boards and was told this player is here. */
  boolean greeted() {
    return greeted;
  }

  /** Asks for this player's live boards, once per connection (also tried on opening). */
  void greet() {
    if (!greeted && available()) {
      greeted = true;
      send(new LiveRequest.Hello());
    }
  }

  /**
   * Any screen opened ({@code ScreenEvents.AFTER_INIT}) or closed: the player stops looking at the
   * board (and editing) once the screen is neither the notebook nor one of its dialogs, however it
   * closed (Escape, death, a portal). Checked after the change of screen, as {@code Gui#setScreen}
   * removes the old one first.
   */
  void screenClosed(Minecraft minecraft) {
    if (!viewed.isEmpty()) {
      minecraft.schedule(
          () -> {
            Screen screen = minecraft.gui.screen();
            if (!viewed.isEmpty() && (screen == null || !isNotebooks(screen))) {
              look(LiveIds.NONE);
            }
          });
    }
  }

  /** The notebook and its dialogs: all the screens of this package. */
  static boolean isNotebooks(Screen screen) {
    return screen.getClass().getPackageName().equals(LiveClient.class.getPackageName());
  }

  /** Looks at a live board, or at none (an empty id); does nothing when it already does. */
  void look(String board) {
    if (board.equals(viewed)) {
      return;
    }
    forgetView();
    viewed = board;
    send(board.isEmpty() ? new LiveRequest.Unview() : new LiveRequest.View(board));
  }

  private void forgetView() {
    viewed = LiveIds.NONE;
    replica = null;
    shownContent = null;
    shownBoard = null;
    askedAgain = false;
    faces = List.of();
    team = Team.NOBODY;
    mouse.clear();
    cursors.clear();
    editors.clear();
    editRequest = null;
    editing = LiveIds.NONE;
    Component lost = Component.translatable("notebook.live.lost");
    stopEditor(lost);
    List<BoardSource.SaveAnswer> unanswered = List.copyOf(saves.values());
    saves.clear();
    unanswered.forEach(answer -> answer.refused(lost, false));
  }

  private void stopEditor(Component why) {
    CardEditScreen open = editor;
    editor = null;
    if (open != null) {
      open.stopSaving(why);
    }
  }

  void send(LiveRequest request) {
    send(request, NO_CONTENT);
  }

  /** Sends a request; false when it cannot be sent. */
  boolean send(LiveRequest request, byte[] content) {
    LiveRequestPayload payload = new LiveRequestPayload(LiveMessages.write(request), content);
    if (!available() || !payload.fits()) {
      return false;
    }
    ClientPlayNetworking.send(payload);
    return true;
  }

  // ---------------------------------------------------------------------------------------------
  // What the notebook shows.

  /** This player's live boards, in the order the server lists them. */
  List<LiveUpdate.Entry> entries() {
    return entries;
  }

  /** The live board (or list) chosen in the sidebar, or null when a private one is. */
  LiveUpdate.@Nullable Entry selectedEntry(LiveKind kind) {
    return entry(selected.getOrDefault(kind, LiveIds.NONE));
  }

  /** Chooses a live board or list. */
  void select(LiveUpdate.Entry entry) {
    selected.put(entry.kind(), entry.board());
  }

  /** Chooses no live one: then the notebook's own counts. */
  void selectOwn(LiveKind kind) {
    selected.remove(kind);
  }

  /** The text {@code key} for a board, or its variant for what is not one. */
  static MutableComponent text(LiveKind kind, String key, Object... args) {
    return Component.translatable(kind == LiveKind.BOARD ? key : key + "." + kind.id(), args);
  }

  private LiveUpdate.@Nullable Entry entry(String board) {
    int index = entryIndex(board);
    return index < 0 ? null : entries.get(index);
  }

  private int entryIndex(String board) {
    for (int index = 0; index < entries.size(); index++) {
      if (entries.get(index).board().equals(board)) {
        return index;
      }
    }
    return -1;
  }

  /** What {@link #shownBoard(String)} was made from: the same columns and cards, with their ids. */
  @Nullable LiveContent shownContent(String board) {
    return viewed.equals(board) ? shownContent : null;
  }

  @Nullable Board shownBoard(String board) {
    return viewed.equals(board) ? shownBoard : null;
  }

  private void show(LiveReplica shown) {
    shownContent = shown.shown();
    shownBoard = shownContent.board();
  }

  /** Who else is editing a card of the board looked at, empty for nobody. */
  String editor(String card) {
    return editors.getOrDefault(card, "");
  }

  /** Everyone else on a board, or nobody when it is not the one looked at. */
  List<LiveUpdate.Face> faces(String board) {
    return viewed.equals(board) ? faces : List.of();
  }

  /** Everyone on a board, or nobody when it is not the one looked at. */
  Team team(String board) {
    return viewed.equals(board) ? team : Team.NOBODY;
  }

  /**
   * A player's skin, as the server's list of players has it. Someone not on that list since this
   * player joined gets one of vanilla's (finding theirs would mean asking Mojang) until they come:
   * only for them, the list is asked again on every call.
   */
  Supplier<PlayerSkin> skin(UUID player) {
    PlayerSkin vanilla = DefaultPlayerSkin.get(player);
    return () -> {
      PlayerInfo info = known.get(player);
      if (info == null) {
        info = remember(player);
      }
      return info == null ? vanilla : info.getSkin();
    };
  }

  /** Keeps what the server's list of players says of someone now, if they are on it. */
  private @Nullable PlayerInfo remember(UUID player) {
    ClientPacketListener connection = Minecraft.getInstance().getConnection();
    PlayerInfo online = connection == null ? null : connection.getPlayerInfo(player);
    if (online != null) {
      known.put(player, online);
    }
    return online;
  }

  /** Only the notebook shows faces: its dialogs are left alone. */
  private void facesChanged(Minecraft minecraft, String board, List<LiveUpdate.Face> next) {
    if (board.equals(viewed)) {
      faces = next;
      boolean watched = false;
      for (LiveUpdate.Face face : next) {
        remember(face.player());
        watched |= face.looking();
      }
      mouse.watched(watched);
      cursors.people(next);
      if (minecraft.gui.screen() instanceof NotebookScreen screen) {
        screen.liveChanged(false);
      }
    }
  }

  /** The others' mice on the board looked at. */
  LiveCursors cursors() {
    return cursors;
  }

  /** Whether it is time to work out where this player's mouse is. Asked every frame. */
  boolean shouldPoint(long now) {
    return mouse.due(now);
  }

  /** This player's mouse is there: the others are told if they do not know. */
  void point(Pointer pointer, long now) {
    if (mouse.moved(pointer, now)) {
      send(new LiveRequest.Point(pointer));
    }
  }

  /** The board is covered by a dialog: this player's mouse is not on it. */
  void pointAway() {
    if (mouse.left()) {
      send(new LiveRequest.Point(Pointer.AWAY));
    }
  }

  /** Where the others were last told this player's mouse is. */
  Pointer told() {
    return mouse.told();
  }

  private static List<LiveUpdate.Face> others(Minecraft minecraft, List<LiveUpdate.Face> all) {
    LocalPlayer self = minecraft.player;
    return self == null
        ? all
        : all.stream().filter(face -> !face.player().equals(self.getUUID())).toList();
  }

  private static LiveUpdate.Face looking(LiveUpdate.Face face, UUID player, boolean looking) {
    return face.player().equals(player) ? new LiveUpdate.Face(player, face.name(), looking) : face;
  }

  /** Lays the open notebook out again; its buttons too when what the player may do changed. */
  private static void refresh(Minecraft minecraft, boolean buttons) {
    if (minecraft.gui.screen() instanceof NotebookScreen screen) {
      screen.liveChanged(buttons);
    } else if (minecraft.gui.screen() instanceof LiveMembersScreen screen) {
      screen.liveChanged();
    }
  }

  /**
   * Tells the player, in the chat, how something they asked for ended (the screen shows it too).
   */
  static void log(Minecraft minecraft, Component message) {
    minecraft.gui.hud.getChat().addClientSystemMessage(message);
  }

  /** Tells the player something: over an open screen, and in the chat when it should stay. */
  static void tell(Minecraft minecraft, Component message, boolean keep) {
    boolean covered = minecraft.gui.screen() != null;
    if (covered) {
      SystemToast.addOrUpdate(minecraft.gui.toastManager(), TOAST, TITLE, message);
    }
    if (keep || !covered) {
      minecraft.gui.hud.getChat().addClientSystemMessage(message);
    }
  }

  private static Component refusal(LiveRefusal why, String who) {
    return Component.translatable(REFUSED_KEY + why.id(), who);
  }

  static Component roleName(LiveRole role) {
    return Component.translatable(ROLE_KEY + role.id());
  }

  // ---------------------------------------------------------------------------------------------
  // Changing the board looked at.

  /** Why something was not done. */
  private record Refusal(LiveRefusal why, String who) {
    private Component message() {
      return refusal(why, who);
    }

    /** Whether the same may work later, or with less text. */
    private boolean canRetry() {
      return switch (why) {
        case FULL, TOO_BIG, STOPPING, TOO_FAST, UNAVAILABLE -> true;
        case GONE, NOT_ALLOWED, LOCKED, INVALID -> false;
      };
    }
  }

  /** Makes a change; the player is told if it cannot be made. */
  void change(String board, BoardChange change) {
    Refusal no = make(board, nextNumber++, change);
    if (no != null) {
      tell(Minecraft.getInstance(), no.message(), false);
    }
  }

  /** Adds or replaces a card; its editor hears how it ended. */
  void save(String board, BoardChange change, BoardSource.SaveAnswer answer) {
    int number = nextNumber++;
    Refusal no = make(board, number, change);
    if (no == null) {
      saves.put(number, answer);
    } else {
      answer.refused(no.message(), no.canRetry());
    }
  }

  /**
   * Shows a change at once and sends it to the server; it is undone if the server says no.
   *
   * @return why it cannot be made (nothing was sent), or null
   */
  private @Nullable Refusal make(String board, int number, BoardChange change) {
    LiveReplica shown = replica;
    if (shown == null || !viewed.equals(board)) {
      return new Refusal(LiveRefusal.GONE, "");
    }
    String who = editorTouchedBy(shown.shown(), change);
    if (!who.isEmpty()) {
      return new Refusal(LiveRefusal.LOCKED, who);
    }
    LiveRefusal why =
        tooBig(shown.shown(), change) ? LiveRefusal.TOO_BIG : shown.change(number, change);
    if (why != null) {
      return new Refusal(why, "");
    }
    if (change instanceof BoardChange.DeleteCard) {
      // The server ends the edit with it.
      editor = null;
      editing = LiveIds.NONE;
    }
    show(shown);
    send(new LiveRequest.Change(board, number, change));
    return null;
  }

  /** The server saved a card: its edit is over there, and its editor closes. */
  private void saved(int number) {
    BoardSource.SaveAnswer answer = saves.remove(number);
    if (answer == null) {
      return;
    }
    if (answer == editor) {
      editor = null;
      editing = LiveIds.NONE;
    }
    answer.saved();
  }

  /** Checked before sending, so a text too long is still in its editor. */
  private static boolean tooBig(LiveContent content, BoardChange change) {
    return (change instanceof BoardChange.AddCard || change instanceof BoardChange.ReplaceCard)
        && content.apply(change) instanceof LiveContent.Outcome.Applied(LiveContent next)
        && LiveJson.write(next).length > NotebookLimits.MAX_LIVE_BOARD_BYTES;
  }

  /** Who else is editing a card this change would tick, move or delete, empty for nobody. */
  private String editorTouchedBy(LiveContent content, BoardChange change) {
    return switch (change) {
      case BoardChange.TickCard tick -> editor(tick.card());
      case BoardChange.TickSubtask tick -> editor(tick.card());
      case BoardChange.MoveCard move -> editor(move.card());
      case BoardChange.DeleteCard delete -> editor(delete.card());
      case BoardChange.DeleteColumn delete -> {
        int index = content.columnIndex(delete.column());
        if (index >= 0) {
          LiveColumn column = content.columns().get(index);
          for (LiveCard card : column.cards()) {
            if (!editor(card.id()).isEmpty()) {
              yield editor(card.id());
            }
          }
        }
        yield "";
      }
      default -> "";
    };
  }

  /** Asks to edit a card; the request hears the answer. */
  void requestEdit(String board, String card, LiveBoard.Request request) {
    editRequest = request;
    send(new LiveRequest.Edit(board, card));
  }

  /** The editor of the card this player is editing: it is told if the edit is lost. */
  void editorOpened(CardEditScreen screen) {
    editor = screen;
  }

  void endEdit() {
    String card = editing;
    editor = null;
    editing = LiveIds.NONE;
    if (!viewed.isEmpty() && !card.isEmpty()) {
      send(new LiveRequest.EndEdit(viewed, card));
    }
  }

  /**
   * The server lets this player edit a card. Fast clicks ask more than once, so an answer may be
   * for the card already open (nothing to do) or for one no longer wanted (given back by name,
   * which never touches another).
   */
  private void editGranted(Minecraft minecraft, String board, String card) {
    if (board.equals(viewed) && card.equals(editing)) {
      return;
    }
    LiveBoard.Request request = editRequest;
    boolean wanted = board.equals(viewed) && request != null && request.card().equals(card);
    if (wanted) {
      editRequest = null;
    }
    if (wanted && minecraft.gui.screen() instanceof NotebookScreen screen && !screen.dragging()) {
      editing = card;
      request.granted();
    } else {
      send(new LiveRequest.EndEdit(board, card));
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Sharing: the owner.

  /** Whether this private board is on its way to the server (it cannot change meanwhile). */
  boolean converting(Board board) {
    Conversion current = conversion;
    return current != null && board == current.board();
  }

  /** Whether another board can be shared now (one at a time). */
  boolean canConvert() {
    return conversion == null && store.editable() && available();
  }

  /**
   * Asks the server to make a board of the notebook a live one.
   *
   * @param bytes the board with its places, as a share carries it
   */
  void convert(Board board, byte[] bytes, List<LiveRequest.Guest> guests) {
    if (!canConvert()) {
      return;
    }
    int number = nextNumber++;
    if (send(new LiveRequest.Create(number, guests), bytes)) {
      conversion = new Conversion(number, LiveKind.BOARD, board.title(), board);
    }
  }

  /** Whether a new list can be made now (one thing at a time). */
  boolean canCreate() {
    return conversion == null && available();
  }

  /** Asks the server for a new, empty list of places or album. The notebook is not touched. */
  void create(LiveKind kind, String title, String icon, List<LiveRequest.Guest> guests) {
    if (!canCreate()) {
      return;
    }
    int number = nextNumber++;
    LiveContent empty =
        kind == LiveKind.PHOTOS
            ? LiveContent.ofPhotos(title, icon, List.of())
            : LiveContent.ofPlaces(title, icon, List.of());
    if (send(new LiveRequest.Create(number, guests, kind), LiveJson.write(empty))) {
      conversion = new Conversion(number, kind, title, null);
    }
  }

  void askMembers(String board) {
    send(new LiveRequest.AskMembers(board));
  }

  /** Who is on a board, as last told by the server; empty for another board. */
  List<LiveUpdate.Member> members(String board) {
    return membersOf.equals(board) ? members : List.of();
  }

  void setGuest(String board, UUID player, LiveRole role) {
    send(new LiveRequest.SetGuest(board, new LiveRequest.Guest(player, role)));
  }

  void remove(String board, UUID player) {
    send(new LiveRequest.Remove(board, player));
  }

  void leave(String board) {
    send(new LiveRequest.Leave(board));
  }

  /** Asks for the board back, unless the notebook could not take it. An album is just ended. */
  void stopSharing(Minecraft minecraft, String board) {
    LiveUpdate.Entry entry = entry(board);
    if (entry != null && entry.kind() == LiveKind.PHOTOS) {
      takingBack = board;
      send(new LiveRequest.Stop(board));
      return;
    }
    LiveContent content = shownContent(board);
    store.open(minecraft);
    if (!store.editable()) {
      tell(minecraft, Component.translatable("notebook.live.stop.read_only"), false);
    } else if (content != null && content.addTo(store.notebook()).isEmpty()) {
      tell(minecraft, Component.translatable("notebook.live.stop.no_room"), false);
    } else {
      takingBack = board;
      send(new LiveRequest.Stop(board));
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Sharing: the guest.

  /** The chat button of an invitation ran {@code /handynotebook join <number>}. */
  boolean join(int number, Consumer<Component> reply) {
    for (Invitation invitation : invitations) {
      if (invitation.number() == number) {
        invitations.remove(invitation);
        joining = invitation.from().board();
        send(new LiveRequest.Accept(joining));
        return true;
      }
    }
    reply.accept(Component.translatable("notebook.live.invitation_unknown"));
    return false;
  }

  /** The number of the last invitation received and not accepted, or 0. */
  int lastInvitation() {
    return invitations.isEmpty() ? 0 : invitations.getLast().number();
  }

  private void invited(Minecraft minecraft, LiveUpdate.Invited invited) {
    if (minecraft.isBlocked(invited.ownerId())) {
      return;
    }
    invitations.removeIf(each -> each.from().board().equals(invited.board()));
    if (invitations.size() == MAX_INVITATIONS) {
      invitations.removeFirst();
    }
    int number = nextNumber++;
    invitations.add(new Invitation(number, invited));
    MutableComponent button =
        Component.translatable("notebook.live.join")
            .withStyle(
                style ->
                    style
                        .withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent.RunCommand(JOIN_COMMAND + number))
                        .withHoverEvent(
                            new HoverEvent.ShowText(
                                text(invited.kind(), "notebook.live.join.hover"))));
    minecraft
        .gui
        .hud
        .getChat()
        .addClientSystemMessage(
            text(
                invited.kind(),
                "notebook.live.invited",
                Component.literal(invited.owner()),
                Component.literal(invited.title()),
                roleName(invited.role()),
                button));
  }

  // ---------------------------------------------------------------------------------------------
  // What the server says.

  void received(Minecraft minecraft, LiveUpdatePayload payload) {
    Optional<LiveUpdate> read = LiveMessages.readUpdate(payload.message());
    if (read.isEmpty()) {
      return;
    }
    switch (read.get()) {
      case LiveUpdate.Boards boards -> {
        entries.clear();
        entries.addAll(boards.entries());
        refresh(minecraft, true);
      }
      case LiveUpdate.Listed(LiveUpdate.Entry entry) -> listed(minecraft, entry);
      case LiveUpdate.Unlisted unlisted -> unlisted(minecraft, unlisted);
      case LiveUpdate.Snapshot snapshot -> snapshot(minecraft, snapshot, payload.content());
      case LiveUpdate.Changed(String board, long revision, BoardChange change) -> {
        LiveReplica shown = replica;
        if (shown != null && board.equals(viewed)) {
          shown.changed(revision, change);
          shown(minecraft, shown);
        }
      }
      case LiveUpdate.Applied(String board, long revision, int number) -> {
        LiveReplica shown = replica;
        if (shown != null && board.equals(viewed)) {
          LiveContent before = shown.shown();
          shown.applied(revision, number);
          if (shown.stale() || !before.equals(shown.shown())) {
            shown(minecraft, shown);
          }
        }
        saved(number);
      }
      case LiveUpdate.Refused refused -> refused(minecraft, refused);
      case LiveUpdate.EditGranted(String board, String card) -> editGranted(minecraft, board, card);
      case LiveUpdate.Editor(String board, String card, String who) -> {
        if (board.equals(viewed)) {
          if (who.isEmpty()) {
            editors.remove(card);
          } else {
            editors.put(card, who);
          }
          refresh(minecraft, false);
        }
      }
      case LiveUpdate.Created(int number, String board) -> created(minecraft, number, board);
      case LiveUpdate.Invited invited -> invited(minecraft, invited);
      case LiveUpdate.Members(String board, List<LiveUpdate.Member> list) -> {
        membersOf = board;
        members = list;
        if (minecraft.gui.screen() instanceof LiveMembersScreen screen) {
          screen.liveChanged();
        }
      }
      case LiveUpdate.Faces(String board, List<LiveUpdate.Face> all) -> {
        if (board.equals(viewed)) {
          LocalPlayer self = minecraft.player;
          team = Team.of(all, self == null ? null : self.getUUID(), this);
        }
        facesChanged(minecraft, board, others(minecraft, all));
      }
      case LiveUpdate.Looking(String board, UUID player, boolean looking) -> {
        if (looking && board.equals(viewed)) {
          mouse.joined();
        }
        facesChanged(
            minecraft, board, faces.stream().map(face -> looking(face, player, looking)).toList());
      }
      case LiveUpdate.Pointed(String board, UUID player, Pointer pointer) -> {
        if (board.equals(viewed)) {
          cursors.moved(player, pointer);
        }
      }
      case LiveUpdate.Assigned assigned -> {
        if (!minecraft.isBlocked(assigned.whoId())) {
          tell(
              minecraft,
              Component.translatable(
                  "notebook.live.assigned", assigned.who(), assigned.card(), assigned.title()),
              true);
        }
      }
      case LiveUpdate.Following() -> pins.following();
      case LiveUpdate.Item item -> pins.received(minecraft, item);
      case LiveUpdate.PhotoAdded added -> albums.added(minecraft, added);
      case LiveUpdate.PhotoData(String album, String photo) ->
          albums.received(photo, payload.content());
      case LiveUpdate.Final(String board) -> takeBack(minecraft, board, payload.content());
    }
  }

  private void listed(Minecraft minecraft, LiveUpdate.Entry entry) {
    int index = entryIndex(entry.board());
    if (index < 0) {
      entries.add(entry);
      if (entry.board().equals(joining)) {
        joining = LiveIds.NONE;
        select(entry);
        albums.setAuto(minecraft, entry.board(), false); // Chosen anew each time they join.
        log(minecraft, text(entry.kind(), "notebook.live.joined", entry.title()));
      }
    } else {
      LiveRole before = entries.set(index, entry).role();
      if (before != entry.role()) {
        Component news =
            text(
                entry.kind(),
                entry.role().canEdit()
                    ? "notebook.live.role_changed.edit"
                    : "notebook.live.role_changed.view",
                entry.title());
        tell(minecraft, news, true);
        if (!entry.role().canEdit() && entry.board().equals(viewed)) {
          stopEditor(news);
        }
      }
    }
    refresh(minecraft, true);
  }

  private void unlisted(Minecraft minecraft, LiveUpdate.Unlisted unlisted) {
    entries.removeIf(entry -> entry.board().equals(unlisted.board()));
    pins.unlisted(minecraft, unlisted.board());
    LiveKind kind = unlisted.kind();
    Component news =
        switch (unlisted.reason()) {
          case REMOVED -> text(kind, "notebook.live.removed", unlisted.owner(), unlisted.title());
          case STOPPED -> text(kind, "notebook.live.stopped", unlisted.owner(), unlisted.title());
          case LEFT -> text(kind, "notebook.live.left", unlisted.title());
          case RETURNED -> text(kind, "notebook.live.returned", unlisted.title());
        };
    if (unlisted.board().equals(viewed)) {
      stopEditor(news);
      forgetView();
    }
    selected.values().remove(unlisted.board());
    boolean asked =
        unlisted.reason() == LiveUpdate.Reason.LEFT
            || unlisted.reason() == LiveUpdate.Reason.RETURNED;
    if (asked) {
      log(minecraft, news);
    } else {
      tell(minecraft, news, true);
    }
    refresh(minecraft, true);
  }

  private void snapshot(Minecraft minecraft, LiveUpdate.Snapshot snapshot, byte[] bytes) {
    Optional<LiveContent> content = LiveJson.read(bytes);
    if (!snapshot.board().equals(viewed) || content.isEmpty()) {
      return;
    }
    LiveReplica shown = replica;
    if (shown == null) {
      shown = new LiveReplica(content.get(), snapshot.revision());
      replica = shown;
    } else {
      shown.reset(content.get(), snapshot.revision());
    }
    askedAgain = false;
    editors.clear();
    editors.putAll(snapshot.editors());
    show(shown);
    refresh(minecraft, true);
  }

  /** The replica changed: shows it, or asks for the whole board when a change was missed. */
  private void shown(Minecraft minecraft, LiveReplica shown) {
    if (shown.stale()) {
      if (!askedAgain) {
        askedAgain = true;
        send(new LiveRequest.View(viewed));
      }
      return;
    }
    show(shown);
    refresh(minecraft, false);
  }

  private void refused(Minecraft minecraft, LiveUpdate.Refused refused) {
    Conversion current = conversion;
    if (current != null && refused.number() == current.number()) {
      conversion = null;
      tell(minecraft, refusal(refused.why(), refused.who()), true);
      refresh(minecraft, true);
      return;
    }
    LiveBoard.Request request = editRequest;
    if (refused.number() == 0 && request != null && refused.board().equals(viewed)) {
      editRequest = null;
      if (refused.why() == LiveRefusal.LOCKED && minecraft.gui.screen() instanceof NotebookScreen) {
        request.taken(refused.who());
        return;
      }
    }
    if (refused.number() == 0 && refused.board().equals(viewed)) {
      askedAgain = false;
    }
    Refusal no = new Refusal(refused.why(), refused.who());
    BoardSource.SaveAnswer answer = saves.remove(refused.number());
    if (answer == null || !answer.refused(no.message(), no.canRetry())) {
      tell(minecraft, no.message(), false);
    }
    LiveReplica shown = replica;
    if (shown == null
        && refused.number() == 0
        && refused.board().equals(viewed)
        && !viewed.isEmpty()) {
      // The board could not be opened: back to the player's own.
      if (refused.why() == LiveRefusal.GONE) {
        entries.removeIf(entry -> entry.board().equals(refused.board()));
      }
      selected.values().remove(viewed);
      viewed = LiveIds.NONE;
      refresh(minecraft, true);
      return;
    }
    if (shown != null && refused.board().equals(viewed) && refused.number() != 0) {
      shown.refused(refused.number());
      show(shown);
    }
    refresh(minecraft, false);
  }

  /** The server has the board on disk: only now does it leave the notebook. */
  private void created(Minecraft minecraft, int number, String board) {
    Conversion current = conversion;
    if (current == null || current.number() != number) {
      return;
    }
    conversion = null;
    Board from = current.board();
    if (from != null) {
      takeOut(minecraft, from);
    }
    selected.put(current.kind(), board);
    log(minecraft, text(current.kind(), "notebook.live.started", current.title()));
    refresh(minecraft, true);
  }

  private void takeOut(Minecraft minecraft, Board board) {
    store.open(minecraft);
    Notebook notebook = store.notebook();
    // The same object: had it changed meanwhile, the notebook keeps its version.
    int index = notebook.indexOf(board);
    if (index >= 0 && store.editable()) {
      store.update(notebook.withBoardRemoved(index));
      if (store.selectedBoard() > index) {
        store.selectBoard(store.selectedBoard() - 1);
      }
      store.saveIfDirty(minecraft);
    }
  }

  /**
   * The board comes back: saved in the notebook first, confirmed after. Only one asked for, once:
   * asking twice must not leave two copies, nor a server add boards on its own.
   */
  private void takeBack(Minecraft minecraft, String board, byte[] bytes) {
    if (!board.equals(takingBack)) {
      return;
    }
    takingBack = LiveIds.NONE;
    Optional<LiveContent> content = LiveJson.read(bytes);
    if (content.isPresent() && content.get().kind() == LiveKind.PHOTOS) {
      send(new LiveRequest.StopDone(board)); // Nothing of it goes to the notebook.
      return;
    }
    store.open(minecraft);
    Notebook before = store.notebook();
    Optional<Notebook> next = content.flatMap(read -> read.addTo(before));
    if (next.isEmpty() || !store.editable()) {
      send(new LiveRequest.StopFailed(board));
      tell(
          minecraft,
          Component.translatable(
              store.editable() ? "notebook.live.stop.no_room" : "notebook.live.stop.read_only"),
          true);
      return;
    }
    Notebook after = next.get();
    Board added = content.get().kind() == LiveKind.BOARD ? after.boards().getLast() : null;
    store.update(after);
    store.saveThen(
        minecraft,
        saved -> {
          if (saved) {
            int index = added == null ? -1 : store.notebook().indexOf(added);
            if (index >= 0) {
              store.selectBoard(index);
            }
            send(new LiveRequest.StopDone(board));
          } else {
            undoTakeBack(before, after, added);
            send(new LiveRequest.StopFailed(board));
            tell(minecraft, Component.translatable("notebook.live.stop.not_saved"), true);
          }
          refresh(minecraft, true);
        });
  }

  /**
   * Nothing of what came back stays, as it is still shared. If the notebook changed while the
   * server was saving it, only an untouched board can be told apart and removed.
   */
  private void undoTakeBack(Notebook before, Notebook after, @Nullable Board added) {
    Notebook now = store.notebook();
    int index = added == null ? -1 : now.indexOf(added);
    if (now == after) {
      store.update(before);
    } else if (index >= 0) {
      store.update(now.withBoardRemoved(index));
    }
  }
}
