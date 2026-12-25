package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.LiveIds;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NoteBoard;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.PlacesLayout;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.ScrollRange;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The notebook: a sidebar with its sections (Boards, with the list of boards and "+ New board";
 * Notes, with its corkboards; Coordinates, the places; Screenshots, with the shared albums) and,
 * right of it, the selected section's {@link SectionView}, which this screen forwards drawing and
 * the mouse to. The screen owns what every section shares: the store, where the player stands
 * ({@link PlayerSpot}, for distances), the notebook's own dialogs, and saving when the player
 * leaves ({@link #removed}).
 *
 * <p>Cost: the sidebar rows are laid out when the notebook changes ({@link #refresh}); a frame
 * walks them without allocating and reads the player's position once. Nothing runs while the screen
 * is closed.
 */
public final class NotebookScreen extends Screen {
  /** Height of the bar at the top of a section with one row of buttons ({@link Toolbar}). */
  static final int TOP_BAR_HEIGHT = 30;

  private static final int SIDEBAR_WIDTH = 118;
  private static final int SIDEBAR_PADDING = 8;
  private static final int SECTION_ROW_HEIGHT = 20;
  private static final int BOARD_ROW_HEIGHT = 18;
  private static final int ICON_SIZE = 16;
  private static final int ICON_TEXT_GAP = 4;

  /** How far above the point it is given vanilla puts a tooltip (DefaultTooltipPositioner). */
  private static final int TOOLTIP_RISE = 12;

  private static final int BOARD_ICON_X = 12;
  private static final int BOARD_TEXT_X = 20;
  private static final int BOARD_ICON_GAP = 3;

  /** From the left of the open section's arrow to its ribbon's end. */
  private static final int ARROW_ROOM = 15;

  /** The names under a section, less than its own. */
  private static final float SMALL_TEXT = 0.875F;

  /** What a row shows until the player picks an icon for it; never stored. */
  private static final ItemStack BOARD_ICON = new ItemStack(Items.BOOKSHELF);

  private static final ItemStack NOTE_BOARD_ICON = new ItemStack(Items.FEATHER);
  private static final ItemStack PLACES_ICON = new ItemStack(Items.MAP);
  private static final ItemStack PHOTOS_ICON = new ItemStack(Items.ITEM_FRAME);

  /** Where the pages meet, a little past the sidebar. */
  private static final int FOLD = SIDEBAR_WIDTH + 3;

  /** From the fold to the section, and from the section to the window's edge. */
  private static final int FOLD_ROOM = 9;

  private static final int PAGE_MARGIN = 10;
  private static final int LINE_HEIGHT = 10;
  private static final int SCROLL_STEP = 16;
  private static final int HINT_WIDTH = 220;
  private static final int NONE = -1;

  /** The sidebar's rows run from the cover's inner edge to just before the fold. */
  private static final int COVER_EDGE = BookLook.EDGE;

  private static final int ROW_RIGHT = SIDEBAR_WIDTH - 6;

  private static final String ELLIPSIS = "…";
  private static final Component NEW_BOARD = Component.translatable("notebook.board.new");
  private static final Component OWN_PLACES = Component.translatable("notebook.place.own");
  private static final Component NEW_PLACES = Component.translatable("notebook.place.list.new");
  private static final Component OWN_PHOTOS = Component.translatable("notebook.album.own");
  private static final Component NEW_PHOTOS = Component.translatable("notebook.album.new");

  /** {@code Section.values()} clones its array on every call: read once. */
  private static final Section[] SECTIONS = Section.values();

  private static final Component SETTINGS = Component.translatable("notebook.settings");
  private static final Component PICK_ICON = Component.translatable("notebook.icon.title");
  private static final Component FOLD_ROWS = Component.translatable("notebook.section.fold");
  private static final Component UNFOLD = Component.translatable("notebook.section.unfold");
  private static final int SETTINGS_BUTTON_HEIGHT = 20;

  /** Marks a live board in the sidebar, like the Share icon of a column. */
  private static final String LIVE_MARK = "✉ ";

  /** What a sidebar row is: a section, what it holds (its own or shared), or "+ New". */
  private enum Row {
    SECTION,
    BOARD,
    LIVE_BOARD,
    NEW_BOARD,
    NOTE_BOARD,
    NEW_NOTE_BOARD,
    OWN_PLACES,
    LIVE_PLACES,
    NEW_PLACES,
    OWN_PHOTOS,
    LIVE_PHOTOS,
    NEW_PHOTOS
  }

  /**
   * A row of the sidebar.
   *
   * @param arg which section or board
   * @param icon the board's, or its kind's when it has none; empty for the "+ New …" rows
   * @param canSetIcon whether a click on its icon changes it: the open one, if this player may
   * @param tooltip whose live board it is, or a name that was cut; null for the others
   */
  private record SidebarRow(
      Row kind,
      int arg,
      int top,
      int height,
      FormattedCharSequence text,
      ItemStack icon,
      boolean selected,
      boolean canSetIcon,
      @Nullable Component tooltip) {
    private SidebarRow at(int newTop) {
      return new SidebarRow(kind, arg, newTop, height, text, icon, selected, canSetIcon, tooltip);
    }
  }

  /** The letter of the rows under a section, against the section's own. */
  private float rowTextScale = 1F;

  /** The icons of those rows, against a whole one: {@link #iconScale}. */
  private float rowIconScale = 1F;

  /** Where the names of those rows start, with an icon or without: they stay in line. */
  private int rowTextX;

  /** Whether the open section's rows are put away; the next section opened shows its own. */
  private boolean folded;

  private final @Nullable Screen parent;
  private final NotebookStore store;
  private final LiveClient live;
  private final SettingsStore settings;
  private final BoardView boardView;
  private final NotesView notesView;
  private final PlacesView placesView;
  private final Photos photos;
  private final PhotosView photosView;
  private final PlayerSpot spot = new PlayerSpot();
  private Section section = Section.BOARDS;
  private boolean childOpen;

  // The board shown and where it comes from, set by findBoard().
  private @Nullable BoardSource source;
  private @Nullable Board board;

  // What the notebook allows now (read-only, limits), set by refresh().
  private boolean canAddBoard;

  private boolean canAddNoteBoard;

  /** Shared lists and albums: where the server has Notebook. */
  private boolean canAddLive;

  // Sidebar rows, rebuilt by refresh().
  private final List<SidebarRow> rows = new ArrayList<>();
  private int sidebarContentHeight;
  private int sidebarScroll;
  private List<FormattedCharSequence> noticeLines = List.of();
  private List<FormattedCharSequence> hintLines = List.of();

  // Section area, set by init().
  private int areaLeft;
  private int areaRight;

  NotebookScreen(
      @Nullable Screen parent,
      NotebookStore store,
      LiveClient live,
      SettingsStore settings,
      Photos photos) {
    super(Component.translatable("notebook.title"));
    this.parent = parent;
    this.store = store;
    this.live = live;
    this.settings = settings;
    this.boardView = new BoardView(this, store, live, font);
    this.notesView = new NotesView(this, store, font);
    this.placesView = new PlacesView(this, store, live, settings, font);
    this.photos = photos;
    this.photosView = new PhotosView(this, live, photos, font);
  }

  private SectionView view() {
    return switch (section) {
      case BOARDS -> boardView;
      case NOTES -> notesView;
      case PLACES -> placesView;
      case PHOTOS -> photosView;
    };
  }

  /** The index of the notebook's board shown, or -1 when there is none or a live one is shown. */
  int selectedBoard() {
    int count = store.notebook().boards().size();
    return count == 0 || live.selectedEntry(LiveKind.BOARD) != null
        ? NONE
        : Math.clamp(store.selectedBoard(), 0, count - 1);
  }

  /** The board shown, or null without boards or while a live one is on its way. */
  @Nullable Board board() {
    return board;
  }

  /** Where the board shown comes from, or null without boards. */
  @Nullable BoardSource source() {
    return source;
  }

  private void findBoard() {
    LiveUpdate.Entry entry = live.selectedEntry(LiveKind.BOARD);
    int selected = selectedBoard();
    if (entry != null) {
      source = new LiveBoard(live, store, entry);
    } else {
      source = selected == NONE ? null : new PrivateBoard(store, live, selected);
    }
    BoardSource found = source;
    board = found == null ? null : found.board();
  }

  @Override
  protected void init() {
    areaLeft = FOLD + FOLD_ROOM;
    areaRight = width - PAGE_MARGIN;
    LiveUpdate.Entry entry =
        switch (section) {
          case BOARDS -> live.selectedEntry(LiveKind.BOARD);
          case PLACES -> live.selectedEntry(LiveKind.PLACES);
          case PHOTOS -> live.selectedEntry(LiveKind.PHOTOS);
          case NOTES -> null;
        };
    live.look(entry == null ? LiveIds.NONE : entry.board());
    findBoard();
    addButton(
        PaperButton.builder(SETTINGS, button -> openChild(new SettingsScreen(this, settings)))
            .bounds(
                SIDEBAR_PADDING,
                height - SIDEBAR_PADDING - SETTINGS_BUTTON_HEIGHT,
                SIDEBAR_WIDTH - SIDEBAR_PADDING * 2,
                SETTINGS_BUTTON_HEIGHT)
            .build());
    view().init(areaLeft, areaRight, height - BookLook.EDGE);
    refresh();
  }

  /**
   * News about the live boards: lays everything out again.
   *
   * @param buttons also when what the player may do, or which board is shown, may have changed
   */
  void liveChanged(boolean buttons) {
    if (buttons) {
      rebuildWidgets();
    } else {
      refresh();
    }
  }

  /** What is shown changed (a drag, a tick, the dimension): lays it out again. */
  void layOut() {
    refresh();
  }

  /** Whether the player is dragging something. */
  boolean dragging() {
    return view().dragging();
  }

  /** Whose live board it is: "Shared by you", "Shared by Alex" or "Shared by Alex · view only". */
  static Component sharedBy(LiveUpdate.Entry entry) {
    return switch (entry.role()) {
      case OWNER -> Component.translatable("notebook.live.shared_by_you");
      case EDIT -> Component.translatable("notebook.live.shared_by", entry.owner());
      case VIEW -> Component.translatable("notebook.live.shared_by_view_only", entry.owner());
    };
  }

  // ---------------------------------------------------------------------------------------------
  // Shared with the section views.

  <T extends AbstractButton> T addButton(T button) {
    return addRenderableWidget(button);
  }

  /** Replaces the notebook and rebuilds what is drawn. */
  void updateNotebook(Notebook next) {
    store.update(next);
    refresh();
  }

  /**
   * Opens one of the notebook's own dialogs: leaving for it is not leaving the notebook, so {@link
   * #removed} does not save (the dialogs always come back here; a disconnect meanwhile is saved by
   * {@code NotebookStore#disconnected}).
   */
  void openChild(Screen child) {
    childOpen = true;
    minecraft.gui.setScreen(child);
  }

  /** The yes/no screen; either answer comes back here (rebuilt by init). */
  void confirm(Component question, Component details, Runnable onYes) {
    openChild(
        new PaperConfirmScreen(
            confirmed -> {
              if (confirmed) {
                onYes.run();
              }
              minecraft.gui.setScreen(this);
            },
            question,
            details));
  }

  /** The {@code .one} key for one item, else {@code .many} (zero included). */
  static String plural(String key, int count) {
    return key + (count == 1 ? ".one" : ".many");
  }

  /** One line of plain text cut with an ellipsis to {@code maxWidth}. */
  FormattedCharSequence fit(String text, int maxWidth) {
    return fit(font, text, maxWidth);
  }

  /** One line of plain text cut with an ellipsis to {@code maxWidth}. */
  static FormattedCharSequence fit(Font font, String text, int maxWidth) {
    return fit(font, text, maxWidth, Style.EMPTY);
  }

  /** One line of text in {@code style} cut with an ellipsis to {@code maxWidth}. */
  static FormattedCharSequence fit(Font font, String text, int maxWidth, Style style) {
    if (font.width(Component.literal(text).withStyle(style)) <= maxWidth) {
      return Component.literal(text).withStyle(style).getVisualOrderText();
    }
    String cut =
        font.getSplitter()
            .plainHeadByWidth(text, Math.max(0, maxWidth - font.width(ELLIPSIS)), style);
    return Component.literal(cut + ELLIPSIS).withStyle(style).getVisualOrderText();
  }

  /** Where the player stands, read once per frame while the notebook is drawn. */
  PlayerSpot spot() {
    return spot;
  }

  /** The characters of a line of text, without styles (for the GameTest hooks). */
  static String plain(FormattedCharSequence line) {
    StringBuilder text = new StringBuilder();
    line.accept(
        (index, style, codePoint) -> {
          text.appendCodePoint(codePoint);
          return true;
        });
    return text.toString();
  }

  // ---------------------------------------------------------------------------------------------
  // Layout, rebuilt on every change (never per frame).

  /** Rebuilds the sidebar rows and the section's layout from the store's notebook. */
  private void refresh() {
    findBoard();
    canAddBoard = store.editable() && store.notebook().canAddBoard();
    canAddNoteBoard = store.editable() && store.notebook().canAddNoteBoard();
    canAddLive = LiveClient.available();
    Component notice = store.notice();
    noticeLines =
        notice == null ? List.of() : font.split(notice, SIDEBAR_WIDTH - SIDEBAR_PADDING * 2);
    refreshSidebar();
    SectionView view = view();
    view.refresh();
    Component hint = view.hint();
    hintLines = hint == null ? List.of() : font.split(hint, HINT_WIDTH);
  }

  private void refreshSidebar() {
    rows.clear();
    // At GUI scale 1 a smaller letter would lose whole lines of its pixels.
    rowTextScale = minecraft.getWindow().getGuiScale() == 1 ? 1F : SMALL_TEXT;
    rowIconScale = iconScale(minecraft.getWindow().getGuiScale());
    rowTextX = BOARD_ICON_X + rowIconSize() + BOARD_ICON_GAP;
    sidebarContentHeight = SIDEBAR_PADDING;
    for (Section each : SECTIONS) {
      addRow(Row.SECTION, each.ordinal(), each.displayName().getVisualOrderText(), section == each);
      if (each == section && each == Section.BOARDS) {
        addBoardRows();
      } else if (each == section && each == Section.NOTES) {
        addNoteBoardRows();
      } else if (each == section && each == Section.PLACES) {
        addSharedRows(
            LiveKind.PLACES,
            Row.OWN_PLACES,
            OWN_PLACES,
            Row.LIVE_PLACES,
            Row.NEW_PLACES,
            NEW_PLACES);
      } else if (each == section && each == Section.PHOTOS) {
        addSharedRows(
            LiveKind.PHOTOS,
            Row.OWN_PHOTOS,
            OWN_PHOTOS,
            Row.LIVE_PHOTOS,
            Row.NEW_PHOTOS,
            NEW_PHOTOS);
      }
    }
    if (folded) {
      putRowsAway();
    }
    sidebarContentHeight += SIDEBAR_PADDING;
    sidebarScroll = ScrollRange.clamp(sidebarScroll, sidebarContentHeight, sidebarViewHeight());
  }

  /** Leaves only the sections. */
  private void putRowsAway() {
    rows.removeIf(row -> row.kind() != Row.SECTION);
    sidebarContentHeight = SIDEBAR_PADDING;
    for (int index = 0; index < rows.size(); index++) {
      SidebarRow row = rows.get(index);
      rows.set(index, row.at(sidebarContentHeight));
      sidebarContentHeight += row.height();
    }
  }

  /**
   * About two thirds, but always a whole number of screen pixels per pixel of the icon: anything
   * between makes some of its pixels bigger than others. At GUI scale 2 only half would do, too
   * small to tell what it is: there, as at 1, it stays whole.
   */
  private static float iconScale(int guiScale) {
    return (float) Math.ceilDiv(guiScale * 2, 3) / guiScale;
  }

  private int rowIconSize() {
    return Math.round(ICON_SIZE * rowIconScale);
  }

  private void addBoardRows() {
    List<Board> boards = store.notebook().boards();
    int selected = selectedBoard();
    for (int index = 0; index < boards.size(); index++) {
      Board each = boards.get(index);
      boolean open = index == selected;
      addBoardRow(Row.BOARD, index, each.title(), each.icon(), open, open && boardEditable(), null);
    }
    addLiveRows(Row.LIVE_BOARD, LiveKind.BOARD);
    addRow(Row.NEW_BOARD, 0, NEW_BOARD.getVisualOrderText(), false);
  }

  /** The player's live boards, lists of places or albums. */
  private void addLiveRows(Row row, LiveKind kind) {
    List<LiveUpdate.Entry> entries = live.entries();
    LiveUpdate.Entry chosen = live.selectedEntry(kind);
    for (int index = 0; index < entries.size(); index++) {
      LiveUpdate.Entry entry = entries.get(index);
      if (entry.kind() == kind) {
        boolean open = entry == chosen;
        addBoardRow(
            row,
            index,
            LIVE_MARK + entry.title(),
            entry.icon(),
            open,
            open && entry.role().canEdit() && (kind != LiveKind.BOARD || boardEditable()),
            sharedBy(entry));
      }
    }
  }

  /** The player's own, the shared ones and "+ Shared …"; nothing where none can be. */
  private void addSharedRows(
      LiveKind kind, Row ownRow, Component own, Row sharedRow, Row newRow, Component add) {
    boolean any = false;
    for (LiveUpdate.Entry entry : live.entries()) {
      any |= entry.kind() == kind;
    }
    if (!any && !LiveClient.available()) {
      return;
    }
    boolean open = live.selectedEntry(kind) == null;
    String name = own.getString();
    addBoardRow(
        ownRow,
        0,
        name,
        settings.ownIcon(kind),
        open,
        open,
        font.width(name) > nameRoom() ? own : null);
    addLiveRows(sharedRow, kind);
    addRow(newRow, 0, add.getVisualOrderText(), false);
  }

  private void addNoteBoardRows() {
    List<NoteBoard> boards = store.notebook().noteBoards();
    int selected = store.selectedNoteBoard();
    for (int index = 0; index < boards.size(); index++) {
      NoteBoard each = boards.get(index);
      addBoardRow(
          Row.NOTE_BOARD,
          index,
          NotesView.name(each),
          each.icon(),
          index == selected,
          index == selected && store.editable(),
          null);
    }
    addRow(Row.NEW_NOTE_BOARD, 0, NEW_BOARD.getVisualOrderText(), false);
  }

  /** A row for something with a name and an icon, the name cut to the room the icon leaves. */
  private void addBoardRow(
      Row kind,
      int arg,
      String name,
      String icon,
      boolean selected,
      boolean canSetIcon,
      @Nullable Component tooltip) {
    ItemStack own = Looks.icon(icon);
    addRow(
        new SidebarRow(
            kind,
            arg,
            sidebarContentHeight,
            BOARD_ROW_HEIGHT,
            fit(name, nameRoom()),
            own.isEmpty() ? defaultIcon(kind) : own,
            selected,
            canSetIcon,
            tooltip));
  }

  /** How wide a name may be before it is drawn at {@link #rowTextScale}. */
  private int nameRoom() {
    return (int) ((ROW_RIGHT - 1 - rowTextX) / rowTextScale);
  }

  private static ItemStack defaultIcon(Row kind) {
    return switch (kind) {
      case BOARD, LIVE_BOARD -> BOARD_ICON;
      case NOTE_BOARD -> NOTE_BOARD_ICON;
      case OWN_PLACES, LIVE_PLACES -> PLACES_ICON;
      case OWN_PHOTOS, LIVE_PHOTOS -> PHOTOS_ICON;
      case SECTION, NEW_BOARD, NEW_NOTE_BOARD, NEW_PLACES, NEW_PHOTOS -> ItemStack.EMPTY;
    };
  }

  private void addRow(Row kind, int arg, FormattedCharSequence text, boolean selected) {
    int rowHeight = kind == Row.SECTION ? SECTION_ROW_HEIGHT : BOARD_ROW_HEIGHT;
    addRow(
        new SidebarRow(
            kind,
            arg,
            sidebarContentHeight,
            rowHeight,
            text,
            ItemStack.EMPTY,
            selected,
            false,
            null));
  }

  private void addRow(SidebarRow row) {
    rows.add(row);
    sidebarContentHeight += row.height();
  }

  private int sidebarViewHeight() {
    return height - noticeLines.size() * LINE_HEIGHT - SETTINGS_BUTTON_HEIGHT - SIDEBAR_PADDING * 2;
  }

  // ---------------------------------------------------------------------------------------------
  // Sidebar actions.

  /** Opens a section; the one already open puts its rows away, or takes them out again. */
  private void selectSection(Section next) {
    view().cancelPress();
    if (next == section) {
      folded = !folded;
      refresh();
      return;
    }
    folded = false;
    section = next;
    rebuildWidgets();
  }

  private void selectBoard(int board) {
    store.selectBoard(board);
    live.selectOwn(LiveKind.BOARD);
    showSelected();
  }

  private void selectLiveBoard(int index) {
    live.select(live.entries().get(index));
    showSelected();
  }

  /** The player's own places or screenshots. */
  private void selectOwn(LiveKind kind) {
    live.selectOwn(kind);
    showShared();
  }

  /** A shared list or album. */
  private void selectShared(int index) {
    live.select(live.entries().get(index));
    showShared();
  }

  private void showShared() {
    placesView.resetScroll();
    photosView.resetScroll();
    rebuildWidgets();
  }

  /** Asks for the new list's or album's name, then for who gets it. */
  private void newShared(LiveKind kind) {
    if (!LiveClient.available()) {
      return;
    }
    openChild(
        TextPromptScreen.withIconThen(
            this,
            Component.translatable(
                kind == LiveKind.PHOTOS
                    ? "notebook.album.new.title"
                    : "notebook.place.list.new.title"),
            (name, icon) -> ShareScreen.newLive(this, kind, name, icon, live)));
  }

  private void showSelected() {
    boardView.resetScroll();
    boardView.cancelPress();
    rebuildWidgets();
  }

  /** The columns a new board starts with, named in the game's language now: To do, Doing, Done. */
  private static List<String> defaultColumns() {
    return List.of(
        Component.translatable("notebook.column.default.todo").getString(),
        Component.translatable("notebook.column.default.doing").getString(),
        Component.translatable("notebook.column.default.done").getString());
  }

  private void newBoard() {
    if (!canAddBoard) {
      return;
    }
    openChild(
        TextPromptScreen.withIcon(
            this,
            Component.translatable("notebook.board.new.title"),
            "",
            "",
            (name, icon) -> {
              Notebook next = store.notebook().withBoardAdded(name, icon, defaultColumns());
              store.update(next);
              store.selectBoard(next.boards().size() - 1);
              live.selectOwn(LiveKind.BOARD);
              boardView.resetScroll();
            }));
  }

  private void selectNoteBoard(int board) {
    notesView.cancelPress();
    store.selectNoteBoard(board);
    notesView.resetScroll();
    rebuildWidgets();
  }

  private void newNoteBoard() {
    openChild(
        TextPromptScreen.withIcon(
            this,
            Component.translatable("notebook.note_board.new.title"),
            "",
            "",
            (name, icon) -> {
              Notebook next =
                  store.notebook().withNoteBoardAdded(new NoteBoard(name, icon, List.of()));
              store.update(next);
              store.selectNoteBoard(next.noteBoards().size() - 1);
              notesView.resetScroll();
            }));
  }

  // ---------------------------------------------------------------------------------------------
  // Input.

  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    if (super.mouseClicked(event, doubleClick)) {
      return true;
    }
    if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
      return false;
    }
    if (event.x() < SIDEBAR_WIDTH) {
      return clickSidebar((int) event.x(), (int) event.y());
    }
    return view().mouseClicked(event.x(), event.y());
  }

  private boolean clickSidebar(int x, int y) {
    int row = sidebarRowAt(x, y);
    if (row == NONE) {
      return false;
    }
    int arg = rows.get(row).arg();
    if (rows.get(row).canSetIcon() && onIcon(x)) {
      pickIcon(rows.get(row));
      return true;
    }
    switch (rows.get(row).kind()) {
      case SECTION -> selectSection(SECTIONS[arg]);
      case BOARD -> selectBoard(arg);
      case LIVE_BOARD -> selectLiveBoard(arg);
      case NEW_BOARD -> newBoard();
      case NOTE_BOARD -> selectNoteBoard(arg);
      case NEW_NOTE_BOARD -> newNoteBoard();
      case OWN_PLACES -> selectOwn(LiveKind.PLACES);
      case OWN_PHOTOS -> selectOwn(LiveKind.PHOTOS);
      case LIVE_PLACES, LIVE_PHOTOS -> selectShared(arg);
      case NEW_PLACES -> newShared(LiveKind.PLACES);
      case NEW_PHOTOS -> newShared(LiveKind.PHOTOS);
    }
    return true;
  }

  private boolean onIcon(int x) {
    return x >= BOARD_ICON_X && x < BOARD_ICON_X + rowIconSize();
  }

  /** Choosing an icon for what is open, its name untouched. */
  private void pickIcon(SidebarRow row) {
    Consumer<String> onPick =
        switch (row.kind()) {
          case BOARD, LIVE_BOARD -> boardIcon(source);
          case NOTE_BOARD -> notesView::setIcon;
          case OWN_PLACES -> icon -> settings.setOwnIcon(LiveKind.PLACES, icon);
          case OWN_PHOTOS -> icon -> settings.setOwnIcon(LiveKind.PHOTOS, icon);
          case LIVE_PLACES, LIVE_PHOTOS -> {
            LiveUpdate.Entry entry = live.entries().get(row.arg());
            yield icon -> LiveActions.setIcon(live, entry, icon);
          }
          case SECTION, NEW_BOARD, NEW_NOTE_BOARD, NEW_PLACES, NEW_PHOTOS -> null;
        };
    if (onPick != null) {
      openChild(new ItemPickerScreen(this, onPick));
    }
  }

  private static @Nullable Consumer<String> boardIcon(@Nullable BoardSource shown) {
    if (shown == null) {
      return null;
    }
    return icon -> {
      // The name as it is now: someone else may have changed it.
      Board now = shown.board();
      if (now != null) {
        shown.rename(now.title(), icon);
      }
    };
  }

  /** The row drawn there: not on the cover, nor between the rows and the fold. */
  private int sidebarRowAt(int x, int y) {
    int contentY = y + sidebarScroll;
    if (x < COVER_EDGE || x >= ROW_RIGHT || y < COVER_EDGE || y >= sidebarViewHeight()) {
      return NONE;
    }
    for (int index = 0; index < rows.size(); index++) {
      SidebarRow row = rows.get(index);
      if (contentY >= row.top() && contentY < row.top() + row.height()) {
        boolean off =
            row.kind() == Row.NEW_BOARD && !canAddBoard
                || row.kind() == Row.NEW_NOTE_BOARD && !canAddNoteBoard
                || (row.kind() == Row.NEW_PLACES || row.kind() == Row.NEW_PHOTOS) && !canAddLive;
        return off ? NONE : index;
      }
    }
    return NONE;
  }

  @Override
  public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
    if (event.button() == InputConstants.MOUSE_BUTTON_LEFT
        && view().mouseDragged(event.x(), event.y())) {
      return true;
    }
    return super.mouseDragged(event, dragX, dragY);
  }

  @Override
  public boolean mouseReleased(MouseButtonEvent event) {
    if (event.button() == InputConstants.MOUSE_BUTTON_LEFT
        && view().mouseReleased(event.x(), event.y())) {
      return true;
    }
    return super.mouseReleased(event);
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    if (super.mouseScrolled(x, y, scrollX, scrollY)) {
      return true;
    }
    if (x < SIDEBAR_WIDTH) {
      sidebarScroll =
          ScrollRange.clamp(
              sidebarScroll - (int) Math.round(scrollY * SCROLL_STEP),
              sidebarContentHeight,
              sidebarViewHeight());
      return true;
    }
    boolean shift = minecraft.hasShiftDown();
    return view()
        .mouseScrolled(
            x,
            y,
            ScrollRange.horizontal(scrollX, scrollY, shift),
            ScrollRange.vertical(scrollX, scrollY, shift));
  }

  /** Escape drops a drag in progress first; otherwise it closes the notebook. */
  @Override
  public boolean keyPressed(KeyEvent event) {
    SectionView view = view();
    if (view.dragging() && event.isEscape()) {
      view.cancelPress();
      return true;
    }
    return super.keyPressed(event);
  }

  @Override
  public void onClose() {
    minecraft.gui.setScreen(parent);
  }

  /**
   * Leaving the notebook (closed, another screen, disconnected) saves what changed; opening one of
   * its own dialogs does not.
   */
  @Override
  public void removed() {
    view().cancelPress();
    live.pointAway();
    if (childOpen) {
      childOpen = false;
      return;
    }
    photos.release();
    store.saveIfDirty(minecraft);
  }

  // ---------------------------------------------------------------------------------------------
  // Drawing: precomputed arrays only, no allocations.

  /**
   * The open book, in place of vanilla's blurred world (whose subtitles still show); the plain look
   * keeps the world.
   */
  @Override
  public void extractBackground(GuiGraphicsExtractor graphics) {
    if (!BookLook.isBook()) {
      super.extractBackground(graphics);
      BookLook.book(graphics, width, height, FOLD);
      return;
    }
    BookLook.book(graphics, width, height, FOLD);
    minecraft.gui.hud.extractDeferredSubtitles();
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics) {
    int mouseX = graphics.mouseX();
    int mouseY = graphics.mouseY();
    spot.update();
    SectionView view = view();
    boolean drag = view.dragging();
    int hoverX = drag ? NONE : mouseX;
    int hoverY = drag ? NONE : mouseY;
    extractSidebar(graphics, hoverX, hoverY);
    view.extract(graphics, hoverX, hoverY);
    extractHint(graphics);
    if (drag) {
      graphics.extractWithoutMouse(() -> super.extractRenderState(graphics));
    } else {
      super.extractRenderState(graphics);
    }
    if (section == Section.BOARDS) {
      boardView.extractCursors(graphics, mouseX, mouseY, settings.liveCursors());
    }
    if (drag) {
      graphics.nextStratum();
      view.extractDragged(graphics, mouseX, mouseY);
    }
  }

  private void extractSidebar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    int viewBottom = sidebarViewHeight();
    graphics.enableScissor(0, BookLook.EDGE, SIDEBAR_WIDTH, viewBottom);
    int hovered = sidebarRowAt(mouseX, mouseY);
    for (int index = 0; index < rows.size(); index++) {
      SidebarRow row = rows.get(index);
      int top = row.top() - sidebarScroll;
      int bottom = top + row.height();
      if (top >= viewBottom || bottom <= 0) {
        continue;
      }
      boolean open = row.selected() && row.kind() == Row.SECTION;
      if (open) {
        BookLook.bookmark(graphics, COVER_EDGE, top, ROW_RIGHT - COVER_EDGE, row.height());
      } else if (row.selected()) {
        graphics.fill(COVER_EDGE, top, ROW_RIGHT, bottom, BookLook.selectedWash());
      } else if (index == hovered) {
        graphics.fill(COVER_EDGE, top, ROW_RIGHT, bottom, BookLook.hoverWash());
      }
      int textY = top + (row.height() - font.lineHeight) / 2 + 1;
      int iconY = top + (row.height() - ICON_SIZE) / 2;
      if (row.kind() == Row.SECTION) {
        graphics.item(SECTIONS[row.arg()].icon(), SIDEBAR_PADDING, iconY);
        graphics.text(
            font,
            row.text(),
            SIDEBAR_PADDING + ICON_SIZE + ICON_TEXT_GAP,
            textY,
            open ? BookLook.ribbonText() : BookLook.ink(),
            BookLook.textShadow());
        if (open) {
          int arrowY = top + (row.height() - BookLook.ARROW_SIZE) / 2;
          BookLook.arrow(graphics, ROW_RIGHT - ARROW_ROOM, arrowY, !folded);
        }
        if (open && index == hovered) {
          // Past the ribbon's end, not at the mouse: it would cover the arrow.
          graphics.setTooltipForNextFrame(
              font, folded ? UNFOLD : FOLD_ROWS, ROW_RIGHT, textY + TOOLTIP_RISE);
        }
        continue;
      }
      boolean overIcon = index == hovered && row.canSetIcon() && onIcon(mouseX);
      int iconSize = rowIconSize();
      iconY = top + (row.height() - iconSize) / 2;
      if (overIcon) {
        graphics.fill(
            BOARD_ICON_X - 1,
            iconY - 1,
            BOARD_ICON_X + iconSize + 1,
            iconY + iconSize + 1,
            BookLook.hoverWash());
      }
      if (!row.icon().isEmpty()) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(BOARD_ICON_X, iconY);
        graphics.pose().scale(rowIconScale);
        graphics.item(row.icon(), 0, 0);
        graphics.pose().popMatrix();
      }
      int color =
          switch (row.kind()) {
            case LIVE_BOARD, LIVE_PLACES, LIVE_PHOTOS -> BookLook.tealInk();
            case NEW_PLACES, NEW_PHOTOS -> BookLook.addInk(canAddLive, index == hovered);
            case NEW_BOARD -> BookLook.addInk(canAddBoard, index == hovered);
            case NEW_NOTE_BOARD -> BookLook.addInk(canAddNoteBoard, index == hovered);
            default -> BookLook.ink();
          };
      int textX =
          switch (row.kind()) {
            case NEW_BOARD, NEW_NOTE_BOARD, NEW_PLACES, NEW_PHOTOS -> BOARD_TEXT_X;
            default -> rowTextX;
          };
      graphics.pose().pushMatrix();
      graphics.pose().translate(textX, rowTextScale == 1F ? textY : textY + 1);
      graphics.pose().scale(rowTextScale);
      graphics.text(font, row.text(), 0, 0, color, BookLook.textShadow());
      graphics.pose().popMatrix();
      Component tooltip = overIcon ? PICK_ICON : row.tooltip();
      if (index == hovered && tooltip != null) {
        graphics.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
      }
    }
    graphics.disableScissor();
    int noticeY = viewBottom;
    for (int line = 0; line < noticeLines.size(); line++) {
      graphics.text(
          font,
          noticeLines.get(line),
          SIDEBAR_PADDING,
          noticeY,
          BookLook.redInk(),
          BookLook.textShadow());
      noticeY += LINE_HEIGHT;
    }
  }

  private void extractHint(GuiGraphicsExtractor graphics) {
    int centre = (areaLeft + areaRight) / 2;
    int y = (view().top() + height) / 2 - hintLines.size() * LINE_HEIGHT / 2;
    for (int line = 0; line < hintLines.size(); line++) {
      FormattedCharSequence hint = hintLines.get(line);
      graphics.text(
          font, hint, centre - font.width(hint) / 2, y, BookLook.fadedInk(), BookLook.textShadow());
      y += LINE_HEIGHT;
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks: GUI positions of what a player clicks, and the notebook shown.

  /** The notebook this screen shows (and will save). */
  public Notebook shownNotebook() {
    return store.notebook();
  }

  /** The index of the board shown, or -1 without boards. */
  public int shownBoard() {
    return selectedBoard();
  }

  /** Replaces the whole notebook, as if the player had made those changes. */
  public void replaceNotebook(Notebook next) {
    store.update(next);
    rebuildWidgets();
  }

  /** GUI position of the "+ New board" row, or null when the sidebar does not show it. */
  public int @Nullable [] newBoardRow() {
    return sidebarRow(Row.NEW_BOARD, 0);
  }

  /** GUI position of board {@code board}'s row in the sidebar, or null when not shown. */
  public int @Nullable [] boardRow(int board) {
    return sidebarRow(Row.BOARD, board);
  }

  /** GUI position of live board {@code index}'s row in the sidebar, or null when not shown. */
  public int @Nullable [] liveBoardRow(int index) {
    return sidebarRow(Row.LIVE_BOARD, index);
  }

  /** The live board shown, or null when a private one is, or while it is on its way. */
  public @Nullable Board shownLiveBoard() {
    return live.selectedEntry(LiveKind.BOARD) == null ? null : board;
  }

  /** The names of this player's live boards, as listed. */
  public List<String> liveBoards() {
    return liveTitles(LiveKind.BOARD);
  }

  /** The names of this player's shared lists of places, as listed. */
  public List<String> livePlaces() {
    return liveTitles(LiveKind.PLACES);
  }

  private List<String> liveTitles(LiveKind kind) {
    return live.entries().stream()
        .filter(entry -> entry.kind() == kind)
        .map(LiveUpdate.Entry::title)
        .toList();
  }

  /** GUI position of the "My places" row, or null when the sidebar does not show it. */
  public int @Nullable [] ownPlacesRow() {
    return sidebarRow(Row.OWN_PLACES, 0);
  }

  /** GUI position of the row of shared list {@code list}, or null when not shown. */
  public int @Nullable [] livePlacesRow(int list) {
    return sharedRow(Row.LIVE_PLACES, list);
  }

  private int @Nullable [] sharedRow(Row kind, int index) {
    List<SidebarRow> shared = rows.stream().filter(row -> row.kind() == kind).toList();
    return index < shared.size() ? sidebarRow(kind, shared.get(index).arg()) : null;
  }

  /** The names of this player's shared albums, as listed. */
  public List<String> liveAlbums() {
    return liveTitles(LiveKind.PHOTOS);
  }

  /** GUI position of the "My screenshots" row, or null when the sidebar does not show it. */
  public int @Nullable [] ownPhotosRow() {
    return sidebarRow(Row.OWN_PHOTOS, 0);
  }

  /** GUI position of the row of shared album {@code album}, or null when not shown. */
  public int @Nullable [] liveAlbumRow(int album) {
    return sharedRow(Row.LIVE_PHOTOS, album);
  }

  /** GUI position of the "+ Shared album" row, or null when the sidebar does not show it. */
  public int @Nullable [] newAlbumRow() {
    return sidebarRow(Row.NEW_PHOTOS, 0);
  }

  /** GUI position of the shared album's Share button. */
  public int[] shareAlbumButton() {
    return photosView.shareButton();
  }

  /** What the tile of a screenshot says under it. */
  public String photoCaption(int photo) {
    return photosView.captionText(photo);
  }

  /** GUI position of the "+ Shared list" row, or null when the sidebar does not show it. */
  public int @Nullable [] newPlacesRow() {
    return sidebarRow(Row.NEW_PLACES, 0);
  }

  /** GUI position of the shared list's Share button. */
  public int[] sharePlacesButton() {
    return placesView.shareButton();
  }

  /** GUI position of the button that copies one of the player's own places to a shared list. */
  public int[] copyPlaceButton() {
    return placesView.copyButton();
  }

  /** GUI position of "+ New place". */
  public int[] addPlaceButton() {
    return placesView.addButton();
  }

  /** Their ids. */
  public List<String> liveBoardIds() {
    return live.entries().stream().map(LiveUpdate.Entry::board).toList();
  }

  /** Whether the player is dragging something now. */
  public boolean draggingNow() {
    return dragging();
  }

  /** Lays the notebook out again, as a change from another player does. */
  public void layOutAgain() {
    refresh();
  }

  /** Whether this player can change the board shown now. */
  public boolean boardEditable() {
    BoardSource shown = source;
    return shown != null && shown.editable();
  }

  /** The line a card shows while someone else edits it, or empty. */
  public String cardEditor(int column, int card) {
    return boardView.cardEditor(column, card);
  }

  /** Who a card shows it is given to. */
  public List<String> cardPeople(int column, int card) {
    return boardView.cardPeople(column, card);
  }

  /** What a card shows after the faces of who has it. */
  public String cardPeopleLabel(int column, int card) {
    return boardView.cardPeopleLabel(column, card);
  }

  /** GUI position of the first face of who has a card. */
  public int[] cardFace(int column, int card) {
    return boardView.cardFace(column, card);
  }

  /** Who each subtask of a card shows it is given to, empty for nobody. */
  public List<String> subtaskPeople(int column, int card) {
    return boardView.subtaskPeople(column, card);
  }

  /** GUI position of the board's Share button, or null without a board. */
  public int @Nullable [] shareBoardButton() {
    return boardView.shareButton();
  }

  /** GUI position of column {@code column}'s "+ Add card". */
  public int[] addCardButton(int column) {
    return boardView.addCardButton(column);
  }

  /** GUI position of the middle of a card (the column scrolled to the top). */
  public int[] cardCentre(int column, int card) {
    return boardView.cardCentre(column, card);
  }

  /** The subtask lines a card shows, one per subtask. */
  public List<String> cardSubtasks(int column, int card) {
    return boardView.cardSubtasks(column, card);
  }

  /** The subtask progress a card shows ("2/5"), empty without subtasks. */
  public String cardProgress(int column, int card) {
    return boardView.cardProgress(column, card);
  }

  /** What the faces of a live board say, each face's lines, then those of "+N". */
  public List<List<String>> faceTexts() {
    return boardView.faces().texts();
  }

  /** GUI position of the middle of a live board's face. */
  public int[] faceCentre(int face) {
    return boardView.faces().centre(face);
  }

  /** The GUI point another player's mouse is at, or null when it is not on the board. */
  public int @Nullable [] cursorOf(UUID player) {
    return boardView.cursorOf(player);
  }

  /** Where the others were last told this player's mouse is. */
  public Pointer ownPointer() {
    return live.told();
  }

  /** GUI position of the Boards row in the sidebar. */
  public int @Nullable [] boardsRow() {
    return sidebarRow(Row.SECTION, Section.BOARDS.ordinal());
  }

  /** GUI position of the Notes row in the sidebar. */
  public int @Nullable [] notesRow() {
    return sidebarRow(Row.SECTION, Section.NOTES.ordinal());
  }

  /** Whether the Coordinates section is the open one. */
  public boolean showsPlaces() {
    return section == Section.PLACES;
  }

  /** GUI position of the Coordinates row in the sidebar. */
  public int @Nullable [] placesRow() {
    return sidebarRow(Row.SECTION, Section.PLACES.ordinal());
  }

  /** GUI position of the Screenshots row in the sidebar. */
  public int @Nullable [] photosRow() {
    return sidebarRow(Row.SECTION, Section.PHOTOS.ordinal());
  }

  /** GUI position of the icon of the sidebar's open row, or null when it cannot be changed. */
  public int @Nullable [] openIcon() {
    for (SidebarRow row : rows) {
      if (row.canSetIcon()) {
        return new int[] {
          BOARD_ICON_X + rowIconSize() / 2, row.top() - sidebarScroll + row.height() / 2
        };
      }
    }
    return null;
  }

  /** The names of the screenshots shown, in order. */
  public List<String> photosShown() {
    return photosView.names();
  }

  /** Whether every screenshot in view has its picture. */
  public boolean photosLoaded() {
    return photosView.allLoaded();
  }

  /** GUI position of the middle of a screenshot (the section scrolled to the top). */
  public int[] photoCentre(int photo) {
    return photosView.centre(photo);
  }

  /** GUI position of the middle of place {@code place}'s row (the list scrolled to the top). */
  public int[] placeRowCentre(int place) {
    return placesView.rowCentre(place);
  }

  /** The texts place {@code place}'s row shows: name, distance, position, equivalent. */
  public List<String> placeRowTexts(int place) {
    spot.update();
    return placesView.rowTexts(place);
  }

  /** The layout the Coordinates section shows now. */
  public PlacesLayout placesLayout() {
    return placesView.layout();
  }

  /** GUI position of the Coordinates section's list/grid button. */
  public int[] placesLayoutButton() {
    return placesView.layoutButton();
  }

  /** GUI position of the middle of place {@code place}'s tile (the grid scrolled to the top). */
  public int[] placeTileCentre(int place) {
    return placesView.tileCentre(place);
  }

  /** The texts place {@code place}'s tile shows: name, then distance or dimension. */
  public List<String> placeTileTexts(int place) {
    spot.update();
    return placesView.tileTexts(place);
  }

  /** The lines of the tooltip last shown for a hovered place tile. */
  public List<String> placeTooltip() {
    return placesView.tooltipTexts();
  }

  /** The place lines a card shows (name and coordinates, then distance or dimension), or none. */
  public List<String> cardPlaceTexts(int column, int card) {
    spot.update();
    return boardView.cardPlaceTexts(column, card);
  }

  /** Makes every distance shown be remade on the next frame, as when the player moves. */
  public void forgetDistances() {
    spot.forget();
  }

  /** GUI position of a card's pin. */
  public int[] cardPin(int column, int card) {
    return boardView.cardPin(column, card);
  }

  /** GUI position of a sticky note's pin. */
  public int[] notePin(int note) {
    return notesView.notePin(note);
  }

  /** GUI position of the pin of a place's row or tile. */
  public int[] placePin(int place) {
    return placesView.pin(place);
  }

  /** GUI position of the middle of sticky note {@code note} (bottom to top order). */
  public int[] noteCentre(int note) {
    return notesView.noteCentre(note);
  }

  /** GUI position of corkboard {@code board}'s row in the sidebar, or null when not shown. */
  public int @Nullable [] noteBoardRow(int board) {
    return sidebarRow(Row.NOTE_BOARD, board);
  }

  /** GUI position of the "+ New board" row under Notes, or null when not shown. */
  public int @Nullable [] newNoteBoardRow() {
    return sidebarRow(Row.NEW_NOTE_BOARD, 0);
  }

  /** The index of the corkboard shown. */
  public int shownNoteBoard() {
    return store.selectedNoteBoard();
  }

  /** GUI position of the corkboard's Share button. */
  public int[] shareNotesButton() {
    return notesView.shareButton();
  }

  /** GUI position of the box that marks a card done (the column scrolled to the top). */
  public int[] cardBox(int column, int card) {
    return boardView.cardBox(column, card, NONE);
  }

  /** GUI position of a subtask's box on its card (the column scrolled to the top). */
  public int[] subtaskBox(int column, int card, int subtask) {
    return boardView.cardBox(column, card, subtask);
  }

  /** GUI position of the button that shows one dimension's places or all. */
  public int[] placesFilterButton() {
    return placesView.filterButton();
  }

  /** The names of the places shown, in order. */
  public List<String> placesShown() {
    return placesView.shownNames();
  }

  private int @Nullable [] sidebarRow(Row kind, int arg) {
    for (SidebarRow row : rows) {
      if (row.kind() == kind && row.arg() == arg) {
        return new int[] {SIDEBAR_WIDTH / 2, row.top() - sidebarScroll + row.height() / 2};
      }
    }
    return null;
  }
}
