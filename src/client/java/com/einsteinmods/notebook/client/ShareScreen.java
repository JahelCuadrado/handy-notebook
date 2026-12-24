package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveJson;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.network.ShareNotesPayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * Chooses who gets a card, column, board, note or place: "Everyone", or any of the other players
 * online (the client's player list when the screen opened, by name), then sends it once to the
 * server ({@link ShareNotesPayload}), which passes it on. Send stays inactive while nobody is
 * chosen, when the server has no Notebook, or when the content is over {@link
 * NotebookLimits#MAX_SHARE_BYTES} (the line above the buttons says why). Sharing only reads the
 * notebook, so it also works in a read-only one.
 *
 * <p>A board of the player's own can also be shared in real time ({@link #board}): a choice at the
 * top, and per player whether they may only view it or also edit it. Then the board becomes a live
 * one ({@link LiveClient#convert}) for those chosen and nobody else; with nobody chosen, only for
 * its owner, who can invite later. A new list of places or album ({@link #newLive}) can only be
 * shared so.
 *
 * <p>Cost: the content is written once when the screen opens; the rows are widgets remade on open,
 * resize and scroll only. Nothing runs per frame beyond vanilla's own widgets and two lines of
 * text.
 */
public final class ShareScreen extends PaperScreen {
  private static final int MAX_WIDTH = 260;
  private static final int MARGIN = 8;
  private static final int FIELD_HEIGHT = 20;
  private static final int BUTTON_GAP = 4;
  private static final int TITLE_Y = 8;
  private static final int EVERYONE_Y = 24;
  private static final int ROW_HEIGHT = 20;
  private static final int LIST_GAP = 6;
  private static final int LINE_HEIGHT = 10;
  private static final int BYTES_PER_KB = 1024;
  private static final int NONE = -1;
  private static final int MODE_Y = 22;
  private static final int MODE_HEIGHT = 24;
  private static final int EXPLANATION_LINES = 2;

  private static final int ROLE_HEIGHT = 18;

  private static final Component SHARE = Component.translatable("notebook.share");
  private static final Component SEND = Component.translatable("notebook.share.send");
  private static final Component EVERYONE = Component.translatable("notebook.share.everyone");
  private static final Component NO_PLAYERS = Component.translatable("notebook.share.no_players");
  private static final Component NOBODY_TO_CHOOSE =
      Component.translatable("notebook.live.no_players");
  private static final Component NOBODY_CHOSEN =
      Component.translatable("notebook.live.nobody_chosen");
  private static final Component UNAVAILABLE = Component.translatable("notebook.share.unavailable");
  private static final Component COPY = Component.translatable("notebook.live.mode.copy");
  private static final Component REAL_TIME = Component.translatable("notebook.live.mode.live");
  private static final Component BUSY = Component.translatable("notebook.live.busy");
  private static final Component LIVE_UNAVAILABLE =
      Component.translatable("notebook.live.unavailable");
  private static final Component LIVE_READ_ONLY = Component.translatable("notebook.live.read_only");
  private static final String KIND_KEY = "notebook.share.kind.";

  private final Screen back;

  /** A list of places or an album to be made: its name and icon. */
  private record NewLive(LiveKind kind, String title, String icon) {}

  /** What a copy is made of, or null for a new list or album. */
  private final @Nullable SharedContent content;

  private final @Nullable NewLive newLive;
  private final byte[] bytes;
  private final Set<UUID> chosen = new HashSet<>();

  /** The board and what makes it live, or null when only a copy can be shared. */
  private final @Nullable Board board;

  private final @Nullable LiveClient live;
  private final Set<UUID> mayEdit = new HashSet<>();
  private boolean realTime;
  private int liveBytes = NONE;
  private List<FormattedCharSequence> explanation = List.of();
  private List<FormattedCharSequence> noPlayers = List.of();
  private boolean everyone;

  // The other players online when the screen opened, by name; set by the first init().
  private @Nullable List<PlayerInfo> players;
  private final List<PaperCheckbox> rows = new ArrayList<>();
  private int scroll;
  private @Nullable Button sendButton;
  private @Nullable PaperCheckbox everyoneBox;
  private @Nullable Component warning;

  // Layout, set by init().
  private int modeHeight;
  private int listTop;
  private int listBottom;

  ShareScreen(Screen back, SharedContent content) {
    this(back, content, null, null);
  }

  /**
   * Shares a board of the player's own: a copy, or in real time.
   *
   * @param places the notebook's places: those the board links to go along
   */
  static ShareScreen board(Screen back, Board board, List<Place> places, LiveClient live) {
    return new ShareScreen(back, SharedContent.board(board, places), board, live);
  }

  /** Chooses who gets a new list of places or album, and makes it. */
  static ShareScreen newLive(
      Screen back, LiveKind kind, String title, String icon, LiveClient live) {
    return new ShareScreen(back, new NewLive(kind, title, icon), live);
  }

  private ShareScreen(Screen back, NewLive made, LiveClient live) {
    super(
        Component.translatable(
            "notebook.share.title",
            Component.translatable(KIND_KEY + made.kind().id()),
            made.title()));
    this.back = back;
    this.content = null;
    this.newLive = made;
    this.bytes = new byte[0];
    this.board = null;
    this.live = live;
    this.realTime = true;
  }

  private ShareScreen(
      Screen back, SharedContent content, @Nullable Board board, @Nullable LiveClient live) {
    super(
        Component.translatable(
            "notebook.share.title",
            Component.translatable(KIND_KEY + content.kind().name().toLowerCase(Locale.ROOT)),
            content.title()));
    this.back = back;
    this.content = content;
    this.newLive = null;
    this.bytes = content.encode();
    this.board = board;
    this.live = live;
  }

  /** Whether the server takes shares: false without Notebook there, or outside a world. */
  static boolean available() {
    return ClientPlayNetworking.canSend(ShareNotesPayload.TYPE);
  }

  /**
   * A "Share" button that opens {@code screen} (made when pressed), inactive with a tooltip when
   * the server has no Notebook.
   *
   * @param open shows the screen ({@code minecraft.gui::setScreen}, or the notebook's {@code
   *     openChild})
   */
  static Button button(
      Consumer<Screen> open, Supplier<ShareScreen> screen, int x, int y, int width, int height) {
    return button(
        PaperButton.builder(SHARE, pressed -> open.accept(screen.get()))
            .bounds(x, y, width, height));
  }

  private static Button button(Button.Builder builder) {
    boolean available = available();
    if (!available) {
      builder.tooltip(Tooltip.create(UNAVAILABLE));
    }
    Button button = builder.build();
    button.active = available;
    return button;
  }

  /** What {@link #button} says. */
  static Component label() {
    return SHARE;
  }

  /** The width of a {@link #roleButton}: room for either permission. */
  static int roleWidth(Font font) {
    return Toolbar.width(
        font, LiveClient.roleName(LiveRole.VIEW), LiveClient.roleName(LiveRole.EDIT));
  }

  /** The tooltip of a share control that is inactive: the server has no Notebook. */
  static Component unavailable() {
    return UNAVAILABLE;
  }

  @Override
  protected void init() {
    List<PlayerInfo> others = players;
    if (others == null) {
      others = otherPlayers();
      players = others;
    }
    int panel = Math.min(width - MARGIN * 2, MAX_WIDTH);
    int left = (width - panel) / 2;
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    boolean choosesMode = live != null && newLive == null;
    modeHeight = choosesMode ? MODE_HEIGHT : 0;
    if (choosesMode) {
      addModeButtons(left, panel);
    }
    explanation =
        realTime
            ? font.split(
                LiveClient.text(
                    newLive == null ? LiveKind.BOARD : newLive.kind(), "notebook.live.explain"),
                panel)
            : List.of();
    noPlayers = font.split(realTime ? NOBODY_TO_CHOOSE : NO_PLAYERS, panel);
    listTop = EVERYONE_Y + modeHeight + ROW_HEIGHT + LIST_GAP;
    listBottom = buttonsY - LINE_HEIGHT - LIST_GAP;
    everyoneBox =
        addRenderableWidget(
            new PaperCheckbox(
                font,
                left,
                EVERYONE_Y + modeHeight,
                panel,
                EVERYONE,
                everyone,
                ticked -> {
                  everyone = ticked;
                  updateState();
                }));
    // In real time every guest has a permission of their own: they are chosen one by one.
    everyoneBox.visible = !realTime;
    int roleWidth = roleWidth(font);
    int nameWidth = realTime ? panel - roleWidth - BUTTON_GAP : panel;
    int visible = Math.max(0, (listBottom - listTop) / ROW_HEIGHT);
    scroll = Math.clamp(scroll, 0, Math.max(0, others.size() - visible));
    rows.clear();
    for (int index = scroll; index < others.size() && index - scroll < visible; index++) {
      UUID id = others.get(index).getProfile().id();
      rows.add(
          addRenderableWidget(
              new PaperCheckbox(
                  font,
                  left,
                  listTop + (index - scroll) * ROW_HEIGHT,
                  nameWidth,
                  Component.literal(others.get(index).getProfile().name()),
                  chosen.contains(id),
                  ticked -> {
                    if (ticked) {
                      chosen.add(id);
                    } else {
                      chosen.remove(id);
                    }
                    updateState();
                  })));
      if (realTime) {
        addRenderableWidget(
            roleButton(
                mayEdit.contains(id),
                edit -> {
                  if (edit) {
                    mayEdit.add(id);
                  } else {
                    mayEdit.remove(id);
                  }
                },
                left + panel - roleWidth,
                listTop + (index - scroll) * ROW_HEIGHT,
                roleWidth));
      }
    }
    Component send = realTime ? SHARE : SEND;
    ButtonRow row = new ButtonRow(font, left, panel, send, CommonComponents.GUI_CANCEL);
    sendButton =
        addRenderableWidget(
            PaperButton.builder(send, button -> send())
                .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
                .build());
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(1), buttonsY, row.width(1), FIELD_HEIGHT)
            .build());
    updateState();
  }

  /** "Copy" and "Real time": the one in use is the inactive one. */
  private void addModeButtons(int left, int panel) {
    int half = (panel - BUTTON_GAP) / 2;
    Button copy =
        addRenderableWidget(
            PaperButton.builder(COPY, button -> setRealTime(false))
                .bounds(left, MODE_Y, half, FIELD_HEIGHT)
                .build());
    copy.active = realTime;
    Button together =
        addRenderableWidget(
            PaperButton.builder(REAL_TIME, button -> setRealTime(true))
                .bounds(left + half + BUTTON_GAP, MODE_Y, half, FIELD_HEIGHT)
                .build());
    together.active = !realTime;
  }

  private void setRealTime(boolean chosen) {
    realTime = chosen;
    rebuildWidgets();
  }

  /**
   * A button that switches between "View" and "View and edit" (a plain one: vanilla's {@code
   * CycleButton} also switches with the wheel, which scrolls the list here).
   *
   * @param onChange receives whether the player may edit now
   */
  static Button roleButton(boolean edit, Consumer<Boolean> onChange, int x, int y, int width) {
    boolean[] now = {edit};
    return PaperButton.builder(
            LiveClient.roleName(edit ? LiveRole.EDIT : LiveRole.VIEW),
            button -> {
              now[0] = !now[0];
              button.setMessage(LiveClient.roleName(now[0] ? LiveRole.EDIT : LiveRole.VIEW));
              onChange.accept(now[0]);
            })
        .bounds(x, y, width, ROLE_HEIGHT)
        .build();
  }

  /** The players in the server's tab list but this one, by name (case ignored). */
  private List<PlayerInfo> otherPlayers() {
    return otherPlayers(minecraft);
  }

  static List<PlayerInfo> otherPlayers(Minecraft minecraft) {
    ClientPacketListener connection = minecraft.getConnection();
    if (connection == null || minecraft.player == null) {
      return List.of();
    }
    UUID self = minecraft.player.getUUID();
    List<PlayerInfo> others = new ArrayList<>();
    for (PlayerInfo info : connection.getListedOnlinePlayers()) {
      if (!info.getProfile().id().equals(self)) {
        others.add(info);
      }
    }
    others.sort(
        Comparator.comparing(info -> info.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
    return List.copyOf(others);
  }

  /** Greys the player rows under "Everyone", and Send when it cannot send; sets the warning. */
  private void updateState() {
    LiveClient together = live;
    if (realTime && together != null) {
      updateLiveState(together);
      return;
    }
    for (PaperCheckbox row : rows) {
      row.active = !everyone;
    }
    boolean available = available();
    boolean fits = bytes.length <= NotebookLimits.MAX_SHARE_BYTES;
    if (!available) {
      warning = UNAVAILABLE;
    } else if (!fits) {
      warning =
          Component.translatable(
              "notebook.share.too_big",
              (bytes.length + BYTES_PER_KB - 1) / BYTES_PER_KB,
              NotebookLimits.MAX_SHARE_BYTES / BYTES_PER_KB);
    } else {
      warning = null;
    }
    Button send = sendButton;
    if (send != null) {
      List<PlayerInfo> others = players;
      boolean someone = others != null && !others.isEmpty();
      send.active = available && fits && someone && (everyone || !chosen.isEmpty());
    }
  }

  private void updateLiveState(LiveClient together) {
    int size = liveBytes();
    boolean fits = size <= NotebookLimits.MAX_LIVE_BOARD_BYTES;
    if (!LiveClient.available()) {
      warning = LIVE_UNAVAILABLE;
    } else if (!fits) {
      warning =
          Component.translatable(
              "notebook.share.too_big",
              (size + BYTES_PER_KB - 1) / BYTES_PER_KB,
              NotebookLimits.MAX_LIVE_BOARD_BYTES / BYTES_PER_KB);
    } else if (newLive != null) {
      warning = together.canCreate() ? null : BUSY;
    } else {
      warning = together.canConvert() ? null : LIVE_READ_ONLY;
    }
    Button send = sendButton;
    if (send != null) {
      send.active = warning == null;
      send.setMessage(
          chosen.isEmpty()
              ? SHARE
              : Component.translatable("notebook.live.share_with", chosen.size()));
    }
  }

  /** The board's size as a live one (with its ids), measured the first time it matters. */
  private int liveBytes() {
    Board shared = board;
    SharedContent copy = content;
    if (liveBytes == NONE && shared != null && copy != null) {
      liveBytes = LiveJson.write(LiveContent.of(shared, copy.content().places())).length;
    }
    return liveBytes;
  }

  private void send() {
    LiveClient together = live;
    if (realTime && together != null) {
      if (warning == null) {
        List<LiveRequest.Guest> guests = new ArrayList<>();
        for (UUID id : chosen) {
          guests.add(
              new LiveRequest.Guest(id, mayEdit.contains(id) ? LiveRole.EDIT : LiveRole.VIEW));
        }
        Board shared = board;
        NewLive made = newLive;
        if (made != null) {
          together.create(made.kind(), made.title(), made.icon(), guests);
        } else if (shared != null) {
          together.convert(shared, bytes, guests);
        }
        onClose();
      }
      return;
    }
    SharedContent copy = content;
    if (copy == null || !available() || bytes.length > NotebookLimits.MAX_SHARE_BYTES) {
      return;
    }
    ClientPlayNetworking.send(
        new ShareNotesPayload(
            everyone, everyone ? List.of() : List.copyOf(chosen), copy.kind().ordinal(), bytes));
    onClose();
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    List<PlayerInfo> others = players;
    if (others != null && y >= listTop && y < listBottom && scrollY != 0) {
      int next = scroll - (int) Math.signum(scrollY);
      int visible = Math.max(0, (listBottom - listTop) / ROW_HEIGHT);
      next = Math.clamp(next, 0, Math.max(0, others.size() - visible));
      if (next != scroll) {
        scroll = next;
        rebuildWidgets();
      }
      return true;
    }
    return super.mouseScrolled(x, y, scrollX, scrollY);
  }

  @Override
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    BookLook.centred(graphics, font, title, width / 2, TITLE_Y, BookLook.titleInk());
    int explanationY = EVERYONE_Y + modeHeight;
    for (int line = 0; line < Math.min(explanation.size(), EXPLANATION_LINES); line++) {
      BookLook.centred(
          graphics, font, explanation.get(line), width / 2, explanationY, BookLook.fadedInk());
      explanationY += LINE_HEIGHT;
    }
    List<PlayerInfo> others = players;
    if (others != null && others.isEmpty()) {
      int y = listTop + LINE_HEIGHT;
      for (int index = 0; index < noPlayers.size(); index++) {
        BookLook.centred(graphics, font, noPlayers.get(index), width / 2, y, BookLook.fadedInk());
        y += LINE_HEIGHT;
      }
    }
    Component line = warning;
    if (line != null) {
      BookLook.centred(
          graphics, font, line, width / 2, listBottom + LIST_GAP / 2, BookLook.redInk());
    } else if (realTime && chosen.isEmpty()) {
      BookLook.centred(
          graphics, font, NOBODY_CHOSEN, width / 2, listBottom + LIST_GAP / 2, BookLook.fadedInk());
    }
  }

  @Override
  public void onClose() {
    minecraft.gui.setScreen(back);
  }

  /** Client GameTest hook: GUI position of the middle of the "Everyone" box. */
  public int[] everyoneCentre() {
    PaperCheckbox box = Objects.requireNonNull(everyoneBox);
    return new int[] {box.getX() + box.getHeight() / 2, box.getY() + box.getHeight() / 2};
  }

  /** Client GameTest hook: whether Real time is chosen. */
  public boolean realTime() {
    return realTime;
  }

  /** What Share or Send says. */
  public String sendText() {
    return sendButton == null ? "" : sendButton.getMessage().getString();
  }

  /** Client GameTest hook: whether Send is active now. */
  public boolean canSendNow() {
    Button send = sendButton;
    return send != null && send.active;
  }
}
