package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardLayout;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Column;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveIds;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.ScrollRange;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.core.Subtask;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Boards section: the selected board's columns side by side (scrolled sideways) and each
 * column's cards (scrolled on their own). Clicking a card edits it (or only shows it, read-only);
 * clicking the box beside its title or beside a subtask ticks it there; dragging a card past {@link
 * #DRAG_THRESHOLD} moves it to another place or column, dragging a column header reorders the
 * columns. The board comes from a {@link BoardSource}: the player's own notebook, or a live board
 * others change too, so {@link #refresh} can come at any moment: a drag follows its item, or ends
 * when it is gone.
 *
 * <p>Cost: everything drawn is laid out when the notebook changes ({@link #refresh}: wrapped text
 * per card, cached by card identity and the place it links to, and a {@link BoardLayout}). A frame
 * only walks precomputed arrays: visible columns, and per column only its visible cards (found by
 * binary search), without allocating; vanilla's own render states are the only objects a frame
 * creates. A visible card linked to a place keeps its distance line with the {@link
 * PlayerSpot#stamp} it was made for and remakes it only after the player moved to another block.
 */
final class BoardView implements SectionView {
  /** What the board's name keeps of the top bar's first row; a live one's faces go there too. */
  static final int TITLE_ROOM = 64;

  private static final int LIVE_TITLE_ROOM = 100;
  private static final int BUTTON_GAP = 4;
  private static final int MARGIN = 6;
  private static final int COLUMN_WIDTH = 124;
  private static final int COLUMN_GAP = 6;
  static final int HEADER_HEIGHT = 18;
  private static final int ADD_CARD_HEIGHT = 16;
  private static final int CARD_INSET = 4;
  static final int CARD_WIDTH = COLUMN_WIDTH - CARD_INSET * 2;
  private static final int CARD_GAP = 4;
  private static final int CARD_PADDING = 4;
  private static final int LINE_HEIGHT = 10;
  private static final int MAX_TITLE_LINES = 3;
  private static final int MAX_PREVIEW_LINES = 2;
  private static final int ICON_SIZE = 16;
  private static final int ICON_GAP = 2;
  private static final int STRIP_WIDTH = 2;
  private static final int NO_STRIP = 0;

  /** The pin sits this far from a card's top right corner. */
  private static final int PIN_INSET = 2;

  /** The box of a card or a subtask, drawn with fills, and the gap before its text. */
  private static final int SUBTASK_BOX = 7;

  private static final int SUBTASK_GAP = 3;

  /** A box answers a little outside its edges: it is small. */
  private static final int BOX_REACH = 2;

  /** What {@link #boxAt} finds: no box, the card's own, or else a subtask's index. */
  static final int NO_BOX = -1;

  private static final int CARD_BOX = -2;

  /** A linked place takes two lines: its name and coordinates, then its distance. */
  private static final int PLACE_LINES = 2;

  /** A skin's face at its own size, so it is sharp at every GUI scale, and the gap after it. */
  private static final int FACE = 8;

  private static final int FACE_GAP = 2;

  /** Faces on a card; the rest are counted. */
  private static final int MAX_FACES = 3;

  /** Names in the faces' tooltip; it must fit the smallest window. */
  private static final int MAX_NAMES = 12;

  private static final String PLACE_SEPARATOR = " · ";

  /** Notes beyond this many characters never reach the two preview lines: not wrapped. */
  private static final int PREVIEW_CHARS = 240;

  private static final int HEADER_ICON_WIDTH = 10;

  /** Share, rename and delete, right to left from the header's right end. */
  private static final int HEADER_ICONS = 3;

  private static final int TEXT_INSET = 4;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int SCROLL_STEP = 16;
  private static final int DRAG_THRESHOLD = 4;
  private static final int DROP_LINE = 2;
  private static final int NONE = BoardLayout.NONE;

  /** A live board's title sits higher, over the line saying whose it is. */
  private static final int LIVE_TITLE_Y = 8;

  private static final int LIVE_STATUS_Y = 19;
  static final int TITLE_Y = 13;
  static final int TITLE_ICON_Y = 9;
  static final int TITLE_ICON_ROOM = ICON_SIZE + ICON_GAP * 2;

  private static final int FACES_Y = 8;

  private static final Component RENAME_GLYPH = Component.literal("✎");
  private static final Component DELETE_GLYPH = Component.literal("✕");
  private static final Component SHARE_GLYPH = Component.literal("✉");
  private static final Component ADD_CARD = Component.translatable("notebook.card.add");
  private static final Component RENAME_COLUMN = Component.translatable("notebook.column.rename");
  private static final Component DELETE_COLUMN = Component.translatable("notebook.column.delete");
  private static final Component SHARE_COLUMN = Component.translatable("notebook.column.share");

  /** No colour: the lines are kept, and the player may change the look meanwhile. */
  private static final Style DONE_STYLE = Style.EMPTY.withStrikethrough(true);

  /** What the left button is holding down. */
  private enum Press {
    NONE,
    CARD,
    COLUMN
  }

  private final NotebookScreen screen;
  private final NotebookStore store;
  private final LiveClient live;
  private final Font font;

  // What the board allows now (read-only, limits, a server with Notebook), set by refresh().
  private boolean editable;
  private boolean canAddCard;
  private boolean canShare;

  /** Pins are this player's own: on a board only to look at they work too. */
  private boolean canPin;

  private @Nullable Button shareButton;
  private @Nullable Button addColumnButton;

  // The selected board, rebuilt by refresh().
  private boolean shown;
  private FormattedCharSequence status = FormattedCharSequence.EMPTY;
  private final FaceRow faces;

  /** The live board {@link #layout} was made from: the same columns and cards. */
  private @Nullable LiveContent laidOut;

  private String[] columnKeys = new String[0];
  private BoardLayout layout = BoardLayout.of(new int[0][], COLUMN_WIDTH, COLUMN_GAP, CARD_GAP);
  private CardView[][] cardViews = new CardView[0][];
  private FormattedCharSequence[] columnTitles = new FormattedCharSequence[0];
  private FormattedCharSequence boardTitle = FormattedCharSequence.EMPTY;
  private ItemStack boardIcon = ItemStack.EMPTY;
  private Map<Card, CardView> viewCache = new IdentityHashMap<>();

  /** Who the cards in {@link #viewCache} were laid out with. */
  private Team team = Team.NOBODY;

  // Each card's distance line (or its place's dimension), remade when the player moves.
  private FormattedCharSequence[][] distances = new FormattedCharSequence[0][];
  private int[][] distanceStamps = new int[0][];
  private int[] columnScroll = new int[0];
  private int boardScroll;

  // Board area, set by init().
  private int top = NotebookScreen.TOP_BAR_HEIGHT;
  private int boardLeft;
  private int boardRight;
  private int boardBottom;
  private int listTop;
  private int listBottom;
  private int titleRight;

  // A press on a card or a column header, and the drag it may become.
  private Press press = Press.NONE;
  private String pressedBoard = LiveIds.NONE;
  private int pressColumn;
  private int pressCard;
  private BoardSource.@Nullable ColumnRef pressedColumn;
  private BoardSource.@Nullable CardRef pressedCard;

  /** The box pressed on that card ({@link #NO_BOX} for none), and the card as it looked then. */
  private int pressedBox = NO_BOX;

  private @Nullable CardView pressedView;
  private double pressX;
  private double pressY;
  private int grabX;
  private int grabY;
  private boolean dragging;
  private int dropColumn = NONE;
  private int dropGap;
  private double dragMouseX;
  private double dragMouseY;

  BoardView(NotebookScreen screen, NotebookStore store, LiveClient live, Font font) {
    this.screen = screen;
    this.store = store;
    this.live = live;
    this.font = font;
    this.faces = new FaceRow(font, FACES_Y);
  }

  @Override
  public void init(int left, int right, int bottom) {
    boardLeft = left;
    boardRight = right;
    boardBottom = bottom - MARGIN - SCROLL_BAR_THICKNESS;
    shareButton = null;
    addColumnButton = null;
    Toolbar toolbar = new Toolbar(font);
    BoardSource source = screen.source();
    boolean live = false;
    if (source != null && source.board() != null) {
      LiveBoard.About about = source.about();
      live = about != null;
      addButtons(toolbar, source, about == null ? null : about.entry());
    }
    top = toolbar.layOut(left, right, live ? LIVE_TITLE_ROOM : TITLE_ROOM);
    titleRight = toolbar.titleRight();
    listTop = top + HEADER_HEIGHT;
    listBottom = boardBottom - ADD_CARD_HEIGHT;
  }

  /** A live board only has the buttons that do something for this player: a title says more. */
  private void addButtons(Toolbar toolbar, BoardSource source, LiveUpdate.@Nullable Entry entry) {
    boolean canEdit = source.editable();
    LiveRole role = entry == null ? null : entry.role();
    if (entry == null) {
      // A copy only reads: sharing stays on in a read-only notebook.
      shareButton =
          toolbar.add(
              screen.addButton(
                  ShareScreen.button(
                      screen::openChild, this::shareBoard, 0, 0, 0, Toolbar.BUTTON_HEIGHT)));
    } else if (role == LiveRole.OWNER) {
      shareButton = boardButton(toolbar, "notebook.share", () -> showMembers(entry));
    }
    if (role != LiveRole.VIEW) {
      boardButton(toolbar, "notebook.board.edit", this::editBoard).active = canEdit;
    }
    if (entry == null) {
      boardButton(toolbar, "notebook.board.delete", this::deleteBoard).active = canEdit;
    } else if (role != LiveRole.OWNER) {
      boardButton(toolbar, "notebook.live.leave", () -> leaveBoard(entry));
    }
    if (role != LiveRole.VIEW) {
      addColumnButton = boardButton(toolbar, "notebook.column.add", this::addColumn);
    }
  }

  private Button boardButton(Toolbar toolbar, String key, Runnable action) {
    return toolbar.add(
        screen.addButton(
            PaperButton.builder(Component.translatable(key), button -> action.run())
                .size(0, Toolbar.BUTTON_HEIGHT)
                .build()));
  }

  @Override
  public int top() {
    return top;
  }

  private void showMembers(LiveUpdate.Entry entry) {
    screen.openChild(new LiveMembersScreen(screen, live, entry));
  }

  private ShareScreen shareBoard() {
    Board board = screen.board();
    return ShareScreen.board(
        screen, board == null ? Board.named("") : board, store.notebook().places(), live);
  }

  /** Forgets the scroll offsets (another board is shown). */
  void resetScroll() {
    boardScroll = 0;
    columnScroll = new int[0];
    columnKeys = new String[0];
  }

  // ---------------------------------------------------------------------------------------------
  // Layout, rebuilt on every change (never per frame).

  @Override
  public void refresh() {
    BoardSource source = screen.source();
    Board board = source == null ? null : source.board();
    shown = board != null;
    editable = source != null && source.editable();
    canPin = store.editable();
    canShare = ShareScreen.available();
    canAddCard = source != null && source.canAddCard();
    Button addColumn = addColumnButton;
    if (addColumn != null) {
      addColumn.active = editable && board != null && board.canAddColumn();
    }
    LiveBoard.About about = source == null ? null : source.about();
    // The faces take half of the title's room, or more when not even one fits there.
    boardIcon = board == null ? ItemStack.EMPTY : Looks.icon(board.icon());
    int titleRoom = titleRight - titleLeft();
    faces.layOut(
        about == null ? List.of() : live.faces(about.entry().board()),
        live,
        titleRight,
        titleRoom / 2);
    int titleWidth = titleRoom - (faces.width() == 0 ? 0 : faces.width() + BUTTON_GAP);
    boardTitle =
        board == null ? FormattedCharSequence.EMPTY : screen.fit(board.title(), titleWidth);
    status =
        about == null
            ? FormattedCharSequence.EMPTY
            : screen.fit(NotebookScreen.sharedBy(about.entry()).getString(), titleWidth);
    List<Column> columns = board == null ? List.of() : board.columns();
    int cardWidth = COLUMN_WIDTH - CARD_INSET * 2;
    Team people = source == null ? Team.NOBODY : source.team();
    if (people != team) {
      team = people;
      viewCache = new IdentityHashMap<>();
    }
    Map<Card, CardView> cache = new IdentityHashMap<>();
    Map<String, Place> places = new HashMap<>();
    for (Place place : source == null ? List.<Place>of() : source.places()) {
      places.put(place.id(), place);
    }
    int[][] heights = new int[columns.size()][];
    cardViews = new CardView[columns.size()][];
    distances = new FormattedCharSequence[columns.size()][];
    distanceStamps = new int[columns.size()][];
    columnTitles = new FormattedCharSequence[columns.size()];
    for (int column = 0; column < columns.size(); column++) {
      List<Card> cards = columns.get(column).cards();
      heights[column] = new int[cards.size()];
      cardViews[column] = new CardView[cards.size()];
      distances[column] = new FormattedCharSequence[cards.size()];
      distanceStamps[column] = new int[cards.size()];
      Arrays.fill(distanceStamps[column], NONE);
      for (int index = 0; index < cards.size(); index++) {
        Card card = cards.get(index);
        Place place = places.get(card.place());
        String editor = source == null ? "" : source.editor(column, index);
        CardView view = viewCache.get(card);
        boolean pinned = source != null && source.pinned(column, index);
        if (view == null
            || view.place() != place
            || view.pinned() != pinned
            || !view.editor().equals(editor)) {
          view = cardView(font, team, card, card.subtasks(), place, editor, pinned, CARD_WIDTH);
        }
        cache.put(card, view);
        cardViews[column][index] = view;
        heights[column][index] = view.height();
      }
      columnTitles[column] =
          screen.fit(
              columns.get(column).title(),
              COLUMN_WIDTH - TEXT_INSET * 2 - HEADER_ICON_WIDTH * HEADER_ICONS - TEXT_INSET);
    }
    viewCache = cache;
    layout = BoardLayout.of(heights, COLUMN_WIDTH, COLUMN_GAP, CARD_GAP);
    // A column keeps its scroll wherever others move it.
    int[] scrolls = new int[columns.size()];
    String[] keys = new String[columns.size()];
    for (int column = 0; column < scrolls.length; column++) {
      keys[column] = source == null ? "" : source.columnKey(column);
      int previous = 0;
      for (int old = 0; old < columnKeys.length; old++) {
        if (columnKeys[old].equals(keys[column])) {
          previous = columnScroll[old];
          break;
        }
      }
      scrolls[column] =
          ScrollRange.clamp(previous, layout.columnContentHeight(column), listBottom - listTop);
    }
    columnScroll = scrolls;
    columnKeys = keys;
    boardScroll = ScrollRange.clamp(boardScroll, layout.contentWidth(), boardRight - boardLeft);
    LiveContent content = about == null ? null : live.shownContent(about.entry().board());
    laidOut = content;
    if (content != null) {
      live.cursors().layOut(content, layout, columnScroll);
    }
    followPress();
  }

  /** What is pressed or dragged may have been moved, or be gone, since the last layout. */
  private void followPress() {
    BoardSource.CardRef card = pressedCard;
    BoardSource.ColumnRef column = pressedColumn;
    if (press == Press.NONE) {
      return;
    }
    if (press == Press.CARD && card != null) {
      pressColumn = card.column();
      pressCard = card.index();
    } else if (column != null) {
      pressColumn = column.index();
    }
    // Another board may be shown now (one that went live, or came back): what was pressed is still
    // found in its own board, but it is not on screen.
    if (!editable
        || !shownBoardId().equals(pressedBoard)
        || pressColumn < 0
        || pressColumn >= cardViews.length
        || press == Press.CARD && !pressedCardShown()) {
      cancelPress();
    } else if (dragging) {
      updateDrop();
    }
  }

  /** Whether the pressed card is on screen and, with a box of it held, looks as it did. */
  private boolean pressedCardShown() {
    CardView[] cards = cardViews[pressColumn];
    return pressCard >= 0
        && pressCard < cards.length
        && (pressedBox == NO_BOX || cards[pressCard] == pressedView);
  }

  /** The live board shown, or {@link LiveIds#NONE} for a private one. */
  private String shownBoardId() {
    BoardSource source = screen.source();
    LiveBoard.About about = source == null ? null : source.about();
    return about == null ? LiveIds.NONE : about.entry().board();
  }

  @Override
  public @Nullable Component hint() {
    BoardSource source = screen.source();
    if (source != null && source.board() == null) {
      return Component.translatable("notebook.live.loading");
    }
    if (source == null ? !store.editable() : !source.editable()) {
      // The red notice says why; inviting edits that are not allowed would only confuse.
      return null;
    }
    Board board = screen.board();
    if (board == null) {
      return Component.translatable("notebook.board.none");
    }
    return board.columns().isEmpty() ? Component.translatable("notebook.column.none") : null;
  }

  private int titleLeft() {
    return boardIcon.isEmpty() ? boardLeft : boardLeft + TITLE_ICON_ROOM;
  }

  /**
   * Wraps a card's texts: beside its icon when it has one (the text then starts {@link #ICON_SIZE}
   * + {@link #ICON_GAP} further right), the title after the box that marks the card done, then its
   * subtask progress on a line of its own, every subtask on a line (a box, then its text cut to the
   * card), then the place it links to (name and coordinates) and a line for its distance, then who
   * else is editing it. On a live board, a subtask ends in the face of who has it, and a line after
   * the place has the faces of who has the card.
   *
   * @param pinned whether it shows the pin at its corner, which the title then leaves free
   */
  static CardView cardView(
      Font font,
      Team team,
      Card card,
      List<Subtask> subtasks,
      @Nullable Place place,
      String editor,
      boolean pinned,
      int cardWidth) {
    int cardTextWidth = cardWidth - CARD_PADDING * 2;
    ItemStack icon = Looks.icon(card.icon());
    int textWidth = icon.isEmpty() ? cardTextWidth : cardTextWidth - ICON_SIZE - ICON_GAP;
    Component title =
        card.done()
            ? Component.literal(card.title()).withStyle(DONE_STYLE)
            : Component.literal(card.title());
    List<FormattedCharSequence> titleLines =
        firstLines(
            font.split(
                title,
                textWidth - SUBTASK_BOX - SUBTASK_GAP - (pinned ? PinIcon.SIZE - PIN_INSET : 0)),
            MAX_TITLE_LINES);
    String text = card.text();
    List<FormattedCharSequence> previewLines =
        text.isEmpty()
            ? List.of()
            : firstLines(
                font.split(Component.literal(NotebookLimits.cut(text, PREVIEW_CHARS)), textWidth),
                MAX_PREVIEW_LINES);
    int total = card.subtasks().size();
    int done = card.subtasksDone();
    FormattedCharSequence progress =
        total == 0
            ? FormattedCharSequence.EMPTY
            : Component.translatable("notebook.card.progress", done, total).getVisualOrderText();
    int shown = subtasks.size();
    List<FormattedCharSequence> subtaskLines = new ArrayList<>(shown);
    Team.@Nullable Person[] subtaskPeople = new Team.Person[shown];
    long ticked = 0;
    int subtaskWidth = textWidth - SUBTASK_BOX - SUBTASK_GAP;
    for (int index = 0; index < shown; index++) {
      Subtask subtask = subtasks.get(index);
      if (subtask.done()) {
        ticked |= 1L << index;
      }
      Team.Person person = team.find(subtask.person());
      subtaskPeople[index] = person;
      subtaskLines.add(
          NotebookScreen.fit(
              font,
              subtask.text(),
              person == null ? subtaskWidth : subtaskWidth - FACE - FACE_GAP,
              subtask.done() ? DONE_STYLE : Style.EMPTY));
    }
    int lines =
        Math.max(1, titleLines.size())
            + previewLines.size()
            + (total == 0 ? 0 : 1 + shown)
            + (place == null ? 0 : PLACE_LINES);
    List<Team.Person> people = team.among(card.people());
    int peopleLine = people.isEmpty() ? NONE : lines++;
    lines += editor.isEmpty() ? 0 : 1;
    FormattedCharSequence editorLine =
        editor.isEmpty()
            ? FormattedCharSequence.EMPTY
            : NotebookScreen.fit(
                font,
                Component.translatable("notebook.live.editing", editor).getString(),
                textWidth);
    FormattedCharSequence placeLine =
        place == null
            ? FormattedCharSequence.EMPTY
            : NotebookScreen.fit(
                font,
                place.name() + PLACE_SEPARATOR + Looks.coordinates(place.x(), place.y(), place.z()),
                textWidth);
    int height = CARD_PADDING * 2 + lines * LINE_HEIGHT - 1;
    if (!icon.isEmpty()) {
      height = Math.max(height, CARD_PADDING * 2 + ICON_SIZE);
    }
    Dye color = card.color();
    return new CardView(
        titleLines,
        previewLines,
        height,
        card.done(),
        icon,
        color == null ? NO_STRIP : Looks.color(color),
        progress,
        total > 0 && done == total,
        List.copyOf(subtaskLines),
        ticked,
        place,
        placeLine,
        editor,
        editorLine,
        List.copyOf(people.subList(0, Math.min(MAX_FACES, people.size()))),
        peopleLabel(font, people, textWidth),
        names(people),
        peopleLine,
        subtaskPeople,
        pinned);
  }

  /** After the faces: the name of the only one, or how many more there are. */
  private static FormattedCharSequence peopleLabel(
      Font font, List<Team.Person> people, int textWidth) {
    if (people.size() == 1) {
      return NotebookScreen.fit(
          font, people.getFirst().label().getString(), textWidth - FACE - FACE_GAP);
    }
    return people.size() <= MAX_FACES
        ? FormattedCharSequence.EMPTY
        : more(people.size() - MAX_FACES);
  }

  private static FormattedCharSequence more(int count) {
    return Component.literal("+" + count).getVisualOrderText();
  }

  private static List<FormattedCharSequence> names(List<Team.Person> people) {
    List<FormattedCharSequence> names = new ArrayList<>();
    for (Team.Person person : people.subList(0, Math.min(MAX_NAMES, people.size()))) {
      names.addAll(person.tooltip());
    }
    if (people.size() > MAX_NAMES) {
      names.add(more(people.size() - MAX_NAMES));
    }
    return List.copyOf(names);
  }

  /**
   * Remakes a card's distance line if the player moved since it was made: the distance and
   * direction in the place's dimension, else that dimension's name. Allocates only then.
   */
  private FormattedCharSequence distance(int column, int card) {
    CardView view = cardViews[column][card];
    Place place = view.place();
    PlayerSpot spot = screen.spot();
    if (place == null || distanceStamps[column][card] == spot.stamp()) {
      FormattedCharSequence made = distances[column][card];
      return made == null ? FormattedCharSequence.EMPTY : made;
    }
    distanceStamps[column][card] = spot.stamp();
    FormattedCharSequence made = distance(font, spot, place, view);
    distances[column][card] = made;
    return made;
  }

  /** How far a card's place is, or its dimension's name from another one, cut to the card. */
  static FormattedCharSequence distance(Font font, PlayerSpot spot, Place place, CardView view) {
    Component distance = spot.distanceTo(place);
    String text = (distance == null ? Looks.dimension(place.dimension()) : distance).getString();
    int width = CARD_WIDTH - CARD_PADDING * 2;
    if (!view.icon().isEmpty()) {
      width -= ICON_SIZE + ICON_GAP;
    }
    return NotebookScreen.fit(font, text, width);
  }

  private static List<FormattedCharSequence> firstLines(
      List<FormattedCharSequence> lines, int max) {
    return List.copyOf(lines.size() <= max ? lines : lines.subList(0, max));
  }

  // ---------------------------------------------------------------------------------------------
  // Changes.

  private void editBoard() {
    BoardSource source = screen.source();
    Board board = screen.board();
    if (source == null || board == null) {
      return;
    }
    screen.openChild(
        TextPromptScreen.withIcon(
            screen,
            Component.translatable("notebook.board.edit.title"),
            board.title(),
            board.icon(),
            (name, icon) -> {
              // What was not touched stays as it is now: someone else may have changed it.
              Board now = source.board();
              Board latest = now == null ? board : now;
              source.rename(
                  name.equals(board.title()) ? latest.title() : name,
                  icon.equals(board.icon()) ? latest.icon() : icon);
            }));
  }

  private void deleteBoard() {
    Board board = screen.board();
    if (board == null || screen.selectedBoard() == NONE) {
      return;
    }
    screen.confirm(
        Component.translatable("notebook.board.delete.title"),
        Component.translatable(
            NotebookScreen.plural("notebook.board.delete.message", board.cardCount()),
            board.title(),
            board.cardCount()),
        () -> {
          // Found again: another board may have left the notebook while this was asked.
          int index = store.notebook().indexOf(board);
          if (index != NONE) {
            store.update(store.notebook().withBoardRemoved(index));
            store.selectBoard(Math.max(0, index - 1));
            resetScroll();
          }
        });
  }

  private void leaveBoard(LiveUpdate.Entry entry) {
    screen.confirm(
        Component.translatable("notebook.live.leave.title"),
        Component.translatable("notebook.live.leave.message", entry.title(), entry.owner()),
        () -> live.leave(entry.board()));
  }

  private void addColumn() {
    BoardSource source = screen.source();
    Board board = screen.board();
    if (source == null || board == null || !board.canAddColumn() || !source.editable()) {
      return;
    }
    screen.openChild(
        new TextPromptScreen(
            screen,
            Component.translatable("notebook.column.new.title"),
            "",
            name -> {
              source.addColumn(name);
              boardScroll = Integer.MAX_VALUE;
            }));
  }

  private void renameColumn(int column) {
    BoardSource source = screen.source();
    Board board = screen.board();
    if (source == null || board == null) {
      return;
    }
    screen.openChild(
        new TextPromptScreen(
            screen,
            Component.translatable("notebook.column.rename.title"),
            board.columns().get(column).title(),
            source.column(column)::rename));
  }

  private void deleteColumn(int column) {
    BoardSource source = screen.source();
    Board board = screen.board();
    if (source == null || board == null) {
      return;
    }
    Column target = board.columns().get(column);
    screen.confirm(
        Component.translatable("notebook.column.delete.title"),
        Component.translatable(
            NotebookScreen.plural("notebook.column.delete.message", target.cards().size()),
            target.title(),
            target.cards().size()),
        source.column(column)::delete);
  }

  /** Shares a column and its cards (with the places they link to); also when read-only. */
  private void shareColumn(int column) {
    BoardSource source = screen.source();
    Board board = screen.board();
    if (source == null || board == null || !canShare) {
      return;
    }
    screen.openChild(
        new ShareScreen(
            screen, SharedContent.column(board.columns().get(column), source.places())));
  }

  private void addCard(int column) {
    BoardSource source = screen.source();
    if (!canAddCard || source == null) {
      return;
    }
    screen.openChild(
        CardEditScreen.forNew(
            screen, source.linkablePlaces(), source.team(), source.column(column)::addCard));
  }

  /** Opens a card's editor, or only shows the card (read-only, or someone else is editing it). */
  private void openCard(int column, int index) {
    BoardSource source = screen.source();
    if (source == null) {
      return;
    }
    source.open(
        column,
        index,
        new BoardSource.CardOpener() {
          @Override
          public void edit(BoardSource.CardEditing editing) {
            CardEditScreen editor =
                CardEditScreen.forCard(screen, source.linkablePlaces(), source.team(), editing);
            if (source.about() != null) {
              live.editorOpened(editor);
            }
            screen.openChild(editor);
          }

          @Override
          public void read(Card card, String editor) {
            screen.openChild(
                CardEditScreen.readOnly(
                    screen, card, source.linkablePlaces(), source.team(), editor));
          }
        });
  }

  private void togglePin(int column, int card) {
    BoardSource source = screen.source();
    if (source != null) {
      source.card(column, card).togglePin();
      screen.layOut();
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Input.

  @Override
  public boolean mouseClicked(double x, double y) {
    Board board = screen.board();
    if (board == null || x < boardLeft || x >= boardRight) {
      return false;
    }
    int column = layout.columnAt((int) x - boardLeft + boardScroll);
    if (column == NONE || y < top || y >= boardBottom) {
      return false;
    }
    int columnLeft = columnLeft(column);
    int fromRight = columnLeft + COLUMN_WIDTH - (int) x;
    if (y < listTop
        && fromRight > HEADER_ICON_WIDTH * 2 + TEXT_INSET / 2
        && fromRight <= HEADER_ICON_WIDTH * HEADER_ICONS + TEXT_INSET / 2) {
      shareColumn(column);
      return true;
    }
    if (canPin && y >= listTop && y < listBottom) {
      int card = layout.cardAt(column, (int) y - listTop + columnScroll[column]);
      if (card != NONE
          && PinIcon.at(
              pinLeft(columnLeft + CARD_INSET), cardTopOnScreen(column, card) + PIN_INSET, x, y)) {
        togglePin(column, card);
        return true;
      }
    }
    if (!editable) {
      // Read-only: a card can still be opened to read it, and a column shared; nothing else.
      int card =
          y >= listTop && y < listBottom
              ? layout.cardAt(column, (int) y - listTop + columnScroll[column])
              : NONE;
      if (card != NONE) {
        openCard(column, card);
      }
      return card != NONE;
    }
    if (y < listTop) {
      if (fromRight <= HEADER_ICON_WIDTH + TEXT_INSET / 2) {
        deleteColumn(column);
      } else if (fromRight <= HEADER_ICON_WIDTH * 2 + TEXT_INSET / 2) {
        renameColumn(column);
      } else {
        press(Press.COLUMN, column, 0, x, y, columnLeft, top);
      }
      return true;
    }
    if (y >= listBottom) {
      addCard(column);
      return true;
    }
    int card = layout.cardAt(column, (int) y - listTop + columnScroll[column]);
    if (card == NONE) {
      return false;
    }
    int cardX = columnLeft + CARD_INSET;
    if (x < cardX || x >= cardX + COLUMN_WIDTH - CARD_INSET * 2) {
      return false;
    }
    int cardY = cardTopOnScreen(column, card);
    press(Press.CARD, column, card, x, y, cardX, cardY);
    pressedView = cardViews[column][card];
    pressedBox = boxAt(cardViews[column][card], (int) x - cardX, (int) y - cardY);
    return true;
  }

  /**
   * The box at a point of a card (from its corner) that a click ticks: {@link #CARD_BOX}, a
   * subtask's index, or {@link #NO_BOX}, also when this player cannot tick it now.
   */
  private int boxAt(CardView view, int x, int y) {
    int boxLeft = CARD_PADDING + (view.icon().isEmpty() ? 0 : ICON_SIZE + ICON_GAP);
    if (!editable
        || !view.editor().isEmpty()
        || x < boxLeft - BOX_REACH
        || x >= boxLeft + SUBTASK_BOX + BOX_REACH
        || y < CARD_PADDING - BOX_REACH) {
      return NO_BOX;
    }
    int line = Math.max(0, y - CARD_PADDING) / LINE_HEIGHT;
    if (line == 0) {
      return CARD_BOX;
    }
    int subtask = line - firstSubtaskLine(view);
    return subtask >= 0 && subtask < view.subtaskLines().size() ? subtask : NO_BOX;
  }

  /** The line of a card its first subtask is on: after the title, the text and the progress. */
  private static int firstSubtaskLine(CardView view) {
    return Math.max(1, view.titleLines().size()) + view.previewLines().size() + 1;
  }

  /** The names behind the faces at a point of a card (from its corner), or null. */
  private static @Nullable List<FormattedCharSequence> namesAt(CardView view, int x, int y) {
    int line = Math.max(0, y - CARD_PADDING) / LINE_HEIGHT;
    if (line == view.peopleLine()) {
      return view.peopleNames();
    }
    int right = COLUMN_WIDTH - CARD_INSET * 2 - CARD_PADDING;
    int subtask = line - firstSubtaskLine(view);
    if (x < right - FACE || x >= right || subtask < 0 || subtask >= view.subtaskPeople().length) {
      return null;
    }
    Team.Person person = view.subtaskPeople()[subtask];
    return person == null ? null : person.tooltip();
  }

  /** Ticks what {@code box} stands for on a card, or clears it. */
  private void tick(BoardSource.CardRef card, CardView view, int box) {
    if (box == CARD_BOX) {
      card.setDone(!view.done());
    } else {
      card.setSubtaskDone(box, (view.subtasksTicked() & 1L << box) == 0);
    }
    screen.layOut();
  }

  private void press(Press kind, int column, int card, double x, double y, int itemX, int itemY) {
    BoardSource source = screen.source();
    if (source == null) {
      return;
    }
    press = kind;
    pressedBoard = shownBoardId();
    pressedColumn = kind == Press.COLUMN ? source.column(column) : null;
    pressedCard = kind == Press.CARD ? source.card(column, card) : null;
    pressColumn = column;
    pressCard = card;
    pressX = x;
    pressY = y;
    grabX = (int) x - itemX;
    grabY = (int) y - itemY;
    pressedBox = NO_BOX;
    dragging = false;
    dropColumn = NONE;
  }

  @Override
  public void cancelPress() {
    press = Press.NONE;
    pressedColumn = null;
    pressedCard = null;
    pressedView = null;
    pressedBox = NO_BOX;
    dragging = false;
    dropColumn = NONE;
  }

  @Override
  public boolean dragging() {
    return dragging;
  }

  @Override
  public boolean mouseDragged(double x, double y) {
    if (press == Press.NONE) {
      return false;
    }
    if (!dragging
        && Math.abs(x - pressX) < DRAG_THRESHOLD
        && Math.abs(y - pressY) < DRAG_THRESHOLD) {
      return true;
    }
    dragging = true;
    // From here it moves the card: what happens to the box no longer matters.
    pressedBox = NO_BOX;
    dragMouseX = x;
    dragMouseY = y;
    updateDrop();
    return true;
  }

  /** Where the dragged card or column would land under the pointer. */
  private void updateDrop() {
    int count = layout.columnCount();
    if (count == 0) {
      dropColumn = NONE;
      return;
    }
    int contentX = (int) dragMouseX - boardLeft + boardScroll;
    if (press == Press.COLUMN) {
      dropColumn = 0;
      dropGap = layout.columnGapAt(contentX);
      return;
    }
    int column = layout.columnAt(contentX);
    if (column == NONE) {
      column = Math.clamp(contentX / (COLUMN_WIDTH + COLUMN_GAP), 0, count - 1);
    }
    dropColumn = column;
    dropGap = layout.cardGapAt(column, (int) dragMouseY - listTop + columnScroll[column]);
  }

  @Override
  public boolean mouseReleased(double x, double y) {
    if (press == Press.NONE) {
      return false;
    }
    boolean dropped = dragging;
    int column = pressColumn;
    int card = pressCard;
    int targetColumn = dropColumn;
    int gap = dropGap;
    BoardSource.CardRef cardRef = pressedCard;
    BoardSource.ColumnRef columnRef = pressedColumn;
    CardView view = pressedView;
    int box = pressedBox;
    cancelPress();
    if (!dropped) {
      if (cardRef != null && view != null && box != NO_BOX) {
        tick(cardRef, view, box);
      } else if (cardRef != null) {
        openCard(column, card);
      }
      return true;
    }
    if (targetColumn == NONE) {
      return true;
    }
    if (cardRef != null) {
      if (targetColumn != column || (gap != card && gap != card + 1)) {
        cardRef.moveTo(targetColumn, gap);
        screen.layOut();
      }
    } else if (columnRef != null && gap != column && gap != column + 1) {
      columnRef.moveTo(gap);
      screen.layOut();
    }
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double sideways, double upDown) {
    if (!shown) {
      return false;
    }
    int column = layout.columnAt((int) x - boardLeft + boardScroll);
    double boardAmount = sideways;
    if (column != NONE && y >= listTop && y < listBottom) {
      // Over a column's cards: up-down scrolls that column, sideways the board.
      columnScroll[column] =
          ScrollRange.clamp(
              columnScroll[column] - (int) Math.round(upDown * SCROLL_STEP),
              layout.columnContentHeight(column),
              listBottom - listTop);
    } else if (sideways == 0) {
      // Elsewhere (headers, gaps) a plain wheel moves the board sideways.
      boardAmount = upDown;
    }
    boardScroll =
        ScrollRange.clamp(
            boardScroll - (int) Math.round(boardAmount * SCROLL_STEP),
            layout.contentWidth(),
            boardRight - boardLeft);
    if (dragging) {
      updateDrop();
    }
    return true;
  }

  // ---------------------------------------------------------------------------------------------
  // Drawing: precomputed arrays only, no allocations.

  private int columnLeft(int column) {
    return boardLeft + layout.columnX(column) - boardScroll;
  }

  private int cardTopOnScreen(int column, int card) {
    return listTop + layout.cardTop(column, card) - columnScroll[column];
  }

  @Override
  public void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    if (!shown) {
      return;
    }
    int titleLeft = titleLeft();
    if (!boardIcon.isEmpty()) {
      graphics.item(boardIcon, boardLeft, TITLE_ICON_Y);
    }
    if (status == FormattedCharSequence.EMPTY) {
      graphics.text(font, boardTitle, titleLeft, TITLE_Y, BookLook.ink(), BookLook.textShadow());
    } else {
      graphics.text(
          font, boardTitle, titleLeft, LIVE_TITLE_Y, BookLook.ink(), BookLook.textShadow());
      graphics.text(
          font, status, titleLeft, LIVE_STATUS_Y, BookLook.tealInk(), BookLook.textShadow());
      faces.extract(graphics, mouseX, mouseY, !dragging);
    }
    graphics.enableScissor(boardLeft, top, boardRight, boardBottom);
    int count = layout.columnCount();
    int stride = COLUMN_WIDTH + COLUMN_GAP;
    int first = Math.min(count, boardScroll / stride);
    for (int column = first; column < count; column++) {
      int left = columnLeft(column);
      if (left >= boardRight) {
        break;
      }
      graphics.nextStratum();
      extractColumn(graphics, column, left, mouseX, mouseY);
    }
    if (dragging && press == Press.COLUMN) {
      int x =
          dropGap < count
              ? columnLeft(dropGap) - (COLUMN_GAP + DROP_LINE) / 2
              : boardLeft + layout.contentWidth() - boardScroll + (COLUMN_GAP - DROP_LINE) / 2;
      graphics.fill(x, top, x + DROP_LINE, boardBottom, BookLook.dropInk());
    }
    graphics.disableScissor();
    int view = boardRight - boardLeft;
    int content = layout.contentWidth();
    if (content > view) {
      int barWidth = Math.max(MARGIN, view * view / content);
      int barX = boardLeft + (view - barWidth) * boardScroll / (content - view);
      graphics.fill(
          barX,
          boardBottom,
          barX + barWidth,
          boardBottom + SCROLL_BAR_THICKNESS,
          BookLook.scrollBar());
    }
  }

  private void extractColumn(
      GuiGraphicsExtractor graphics, int column, int left, int mouseX, int mouseY) {
    int right = left + COLUMN_WIDTH;
    if (dragging && press == Press.COLUMN && pressColumn == column) {
      return;
    }
    BookLook.column(graphics, left, top, COLUMN_WIDTH, boardBottom - top);
    // Header: title, share, rename and delete (share also when read-only).
    int headerTextY = top + (HEADER_HEIGHT - font.lineHeight) / 2 + 1;
    graphics.text(
        font,
        columnTitles[column],
        left + TEXT_INSET,
        headerTextY,
        BookLook.headingInk(),
        BookLook.textShadow());
    graphics.fill(left + TEXT_INSET, listTop - 2, right - TEXT_INSET, listTop - 1, BookLook.rule());
    boolean inHeader = mouseY >= top && mouseY < listTop && mouseX >= left && mouseX < right;
    int deleteX = right - TEXT_INSET / 2 - HEADER_ICON_WIDTH;
    int renameX = deleteX - HEADER_ICON_WIDTH;
    int shareX = renameX - HEADER_ICON_WIDTH;
    boolean overShare = inHeader && mouseX >= shareX && mouseX < renameX;
    boolean overDelete = editable && inHeader && mouseX >= deleteX;
    boolean overRename = editable && inHeader && !overDelete && mouseX >= renameX;
    int shareColor =
        !canShare ? BookLook.disabledInk() : overShare ? BookLook.ink() : BookLook.fadedInk();
    graphics.text(font, SHARE_GLYPH, shareX + 1, headerTextY, shareColor, false);
    if (overShare) {
      graphics.setTooltipForNextFrame(
          font, canShare ? SHARE_COLUMN : ShareScreen.unavailable(), mouseX, mouseY);
    }
    if (editable) {
      graphics.text(
          font,
          RENAME_GLYPH,
          renameX + 1,
          headerTextY,
          overRename ? BookLook.ink() : BookLook.fadedInk(),
          false);
      graphics.text(
          font,
          DELETE_GLYPH,
          deleteX + 1,
          headerTextY,
          overDelete ? BookLook.ink() : BookLook.fadedInk(),
          false);
    }
    if (overRename) {
      graphics.setTooltipForNextFrame(font, RENAME_COLUMN, mouseX, mouseY);
    } else if (overDelete) {
      graphics.setTooltipForNextFrame(font, DELETE_COLUMN, mouseX, mouseY);
    }

    // Cards, only the visible ones.
    graphics.enableScissor(left, listTop, right, listBottom);
    int scroll = columnScroll[column];
    int cards = layout.cardCount(column);
    int cardLeft = left + CARD_INSET;
    int cardWidth = COLUMN_WIDTH - CARD_INSET * 2;
    boolean draggingCard = dragging && press == Press.CARD;
    for (int card = layout.firstCardEndingAfter(column, scroll); card < cards; card++) {
      int cardTop = listTop + layout.cardTop(column, card) - scroll;
      if (cardTop >= listBottom) {
        break;
      }
      CardView view = cardViews[column][card];
      if (draggingCard && pressColumn == column && pressCard == card) {
        continue;
      }
      boolean hovered =
          mouseX >= cardLeft
              && mouseX < cardLeft + cardWidth
              && mouseY >= cardTop
              && mouseY < cardTop + view.height()
              && mouseY >= listTop
              && mouseY < listBottom;
      int box = hovered ? boxAt(view, mouseX - cardLeft, mouseY - cardTop) : NO_BOX;
      extractCard(
          graphics, font, view, distance(column, card), cardLeft, cardTop, hovered, box, false);
      if (hovered && canPin && !dragging) {
        if (!view.pinned()) { // Pinned, its title leaves the corner free.
          BookLook.cardPatch(
              graphics,
              cardLeft,
              cardTop,
              pinLeft(cardLeft),
              cardTop + PIN_INSET,
              PinIcon.SIZE,
              PinIcon.SIZE);
        }
        PinIcon.extractHovered(
            graphics, font, pinLeft(cardLeft), cardTop + PIN_INSET, view.pinned(), mouseX, mouseY);
      }
      List<FormattedCharSequence> names =
          hovered && !dragging ? namesAt(view, mouseX - cardLeft, mouseY - cardTop) : null;
      if (names != null) {
        graphics.setTooltipForNextFrame(font, names, mouseX, mouseY);
      }
    }
    if (draggingCard && dropColumn == column) {
      int y;
      if (cards == 0) {
        y = listTop;
      } else if (dropGap < cards) {
        y = listTop + layout.cardTop(column, dropGap) - scroll - (CARD_GAP + DROP_LINE) / 2;
      } else {
        y = listTop + layout.columnContentHeight(column) - scroll + (CARD_GAP - DROP_LINE) / 2;
      }
      graphics.fill(cardLeft, y, cardLeft + cardWidth, y + DROP_LINE, BookLook.dropInk());
    }
    graphics.disableScissor();
    int content = layout.columnContentHeight(column);
    int view = listBottom - listTop;
    if (content > view) {
      int barHeight = Math.max(MARGIN, view * view / content);
      int barY = listTop + (view - barHeight) * scroll / (content - view);
      graphics.fill(
          right - SCROLL_BAR_THICKNESS, barY, right, barY + barHeight, BookLook.scrollBar());
    }

    // "+ Add card" under the cards.
    boolean overAdd =
        canAddCard
            && mouseX >= left
            && mouseX < right
            && mouseY >= listBottom
            && mouseY < boardBottom;
    if (overAdd) {
      graphics.fill(
          left, listBottom, right, boardBottom - BookLook.PAPER_SHADOW, BookLook.hoverWash());
    }
    graphics.text(
        font,
        ADD_CARD,
        left + TEXT_INSET,
        listBottom + (ADD_CARD_HEIGHT - font.lineHeight) / 2 + 1,
        BookLook.addInk(canAddCard, overAdd),
        false);
  }

  private static int pinLeft(int cardLeft) {
    return cardLeft + CARD_WIDTH - PIN_INSET - PinIcon.SIZE;
  }

  /**
   * @param hoveredBox the box a click would tick ({@link #boxAt}), drawn brighter
   * @param clear whether what is behind shows through its paper
   */
  static void extractCard(
      GuiGraphicsExtractor graphics,
      Font font,
      CardView view,
      FormattedCharSequence distance,
      int x,
      int y,
      boolean hovered,
      int hoveredBox,
      boolean clear) {
    int cardWidth = CARD_WIDTH;
    BookLook.card(graphics, x, y, view.height(), hovered, view.done(), clear);
    boolean edited = view.editorLine() != FormattedCharSequence.EMPTY;
    if (edited) {
      graphics.outline(x, y, cardWidth, view.height(), BookLook.amberInk());
    }
    if (view.stripColor() != NO_STRIP) {
      graphics.fill(x + 1, y + 1, x + 1 + STRIP_WIDTH, y + view.height() - 1, view.stripColor());
    }
    if (view.pinned() && !hovered) {
      PinIcon.extract(graphics, pinLeft(x), y + PIN_INSET);
    }
    int textX = x + CARD_PADDING;
    int textY = y + CARD_PADDING;
    if (!view.icon().isEmpty()) {
      graphics.item(view.icon(), textX, textY);
      textX += ICON_SIZE + ICON_GAP;
    }
    extractBox(graphics, font, textX, textY, view.done(), hoveredBox == CARD_BOX);
    int titleX = textX + SUBTASK_BOX + SUBTASK_GAP;
    int titleColor = view.done() ? BookLook.doneInk() : BookLook.ink();
    List<FormattedCharSequence> title = view.titleLines();
    for (int line = 0; line < title.size(); line++) {
      graphics.text(font, title.get(line), titleX, textY, titleColor, false);
      textY += LINE_HEIGHT;
    }
    if (title.isEmpty()) {
      textY += LINE_HEIGHT;
    }
    List<FormattedCharSequence> preview = view.previewLines();
    for (int line = 0; line < preview.size(); line++) {
      graphics.text(font, preview.get(line), textX, textY, BookLook.fadedInk(), false);
      textY += LINE_HEIGHT;
    }
    if (view.progress() != FormattedCharSequence.EMPTY) {
      graphics.text(
          font,
          view.progress(),
          textX,
          textY,
          view.allSubtasksDone() ? BookLook.greenInk() : BookLook.fadedInk(),
          false);
      textY += LINE_HEIGHT;
    }
    List<FormattedCharSequence> subtasks = view.subtaskLines();
    for (int index = 0; index < subtasks.size(); index++) {
      boolean ticked = (view.subtasksTicked() & 1L << index) != 0;
      extractBox(graphics, font, textX, textY, ticked, hoveredBox == index);
      graphics.text(
          font,
          subtasks.get(index),
          textX + SUBTASK_BOX + SUBTASK_GAP,
          textY,
          ticked ? BookLook.doneInk() : BookLook.ink(),
          false);
      Team.Person person = view.subtaskPeople()[index];
      if (person != null) {
        person.extractFace(graphics, x + cardWidth - CARD_PADDING - FACE, textY, FACE);
      }
      textY += LINE_HEIGHT;
    }
    if (view.place() != null) {
      graphics.text(font, view.placeLine(), textX, textY, BookLook.blueInk(), false);
      graphics.text(font, distance, textX, textY + LINE_HEIGHT, BookLook.greenInk(), false);
      textY += LINE_HEIGHT * PLACE_LINES;
    }
    if (view.peopleLine() != NONE) {
      List<Team.Person> faces = view.faces();
      int faceX = textX;
      for (int index = 0; index < faces.size(); index++) {
        faces.get(index).extractFace(graphics, faceX, textY, FACE);
        faceX += FACE + FACE_GAP;
      }
      graphics.text(font, view.peopleLabel(), faceX, textY, BookLook.fadedInk(), false);
      textY += LINE_HEIGHT;
    }
    if (edited) {
      graphics.text(font, view.editorLine(), textX, textY, BookLook.amberInk(), false);
    }
  }

  /** A box drawn with fills: no glyph a resource pack's font could lack. */
  private static void extractBox(
      GuiGraphicsExtractor graphics, Font font, int x, int textY, boolean ticked, boolean hovered) {
    int y = textY + (font.lineHeight - 1 - SUBTASK_BOX) / 2;
    int color = hovered ? BookLook.ink() : BookLook.iconInk();
    graphics.outline(x, y, SUBTASK_BOX, SUBTASK_BOX, color);
    if (ticked) {
      graphics.fill(x + 2, y + 2, x + SUBTASK_BOX - 2, y + SUBTASK_BOX - 2, BookLook.greenInk());
    }
  }

  /**
   * On a live board: tells the others where this player's mouse is (a few times per second at most)
   * and draws theirs, unless hidden.
   */
  void extractCursors(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean shownHere) {
    BoardSource source = screen.source();
    LiveBoard.About about = source == null ? null : source.about();
    if (about == null || !shown) {
      return;
    }
    long now = Util.getMillis();
    if (live.shouldPoint(now)) {
      live.point(pointer(mouseX, mouseY), now);
    }
    if (shownHere) {
      live.cursors()
          .extract(graphics, font, boardLeft - boardScroll, boardLeft, top, boardRight, listBottom);
    }
  }

  /** What is under the mouse, for whoever has another window. */
  private Pointer pointer(int mouseX, int mouseY) {
    LiveContent content = laidOut;
    int x = mouseX - boardLeft + boardScroll;
    int column = layout.strideAt(x);
    if (content == null
        || column == NONE
        || mouseX < boardLeft
        || mouseX >= boardRight
        || mouseY < top
        || mouseY >= boardBottom) {
      return Pointer.AWAY;
    }
    if (mouseY < listTop) {
      return Pointer.at(content, layout, true, x, mouseY - top);
    }
    // Over "+ Add card" it shows at the end of the list, not on a card scrolled out of sight.
    int y = Math.min(mouseY, listBottom - 1) - listTop + columnScroll[column];
    return Pointer.at(content, layout, false, x, y);
  }

  @Override
  public void extractDragged(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    int x = mouseX - grabX;
    int y = mouseY - grabY;
    if (press == Press.CARD) {
      extractCard(
          graphics,
          font,
          cardViews[pressColumn][pressCard],
          distance(pressColumn, pressCard),
          x,
          y,
          true,
          NO_BOX,
          false);
    } else if (press == Press.COLUMN) {
      BookLook.slip(graphics, x, y, x + COLUMN_WIDTH, y + HEADER_HEIGHT, 0, true);
      graphics.text(
          font,
          columnTitles[pressColumn],
          x + TEXT_INSET,
          y + (HEADER_HEIGHT - font.lineHeight) / 2 + 1,
          BookLook.headingInk(),
          false);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** GUI position of the board's Share button (the top bar), or null without a board. */
  int @Nullable [] shareButton() {
    Button button = shareButton;
    return button == null || screen.board() == null
        ? null
        : new int[] {button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2};
  }

  /** The GUI point another player's mouse is at, or null when it is not on the board. */
  int @Nullable [] cursorOf(UUID player) {
    return live.cursors().point(player, boardLeft - boardScroll, top);
  }

  /** The faces shown in the top bar. */
  FaceRow faces() {
    return faces;
  }

  /** GUI position of column {@code column}'s "+ Add card". */
  int[] addCardButton(int column) {
    return new int[] {columnLeft(column) + COLUMN_WIDTH / 2, listBottom + ADD_CARD_HEIGHT / 2};
  }

  /** GUI position of the box that marks a card done, or of its subtask's when one is given. */
  int[] cardBox(int column, int card, int subtask) {
    CardView view = cardViews[column][card];
    int line = subtask < 0 ? 0 : firstSubtaskLine(view) + subtask;
    int inset = view.icon().isEmpty() ? 0 : ICON_SIZE + ICON_GAP;
    return new int[] {
      columnLeft(column) + CARD_INSET + CARD_PADDING + inset + SUBTASK_BOX / 2,
      cardTopOnScreen(column, card) + CARD_PADDING + line * LINE_HEIGHT + LINE_HEIGHT / 2
    };
  }

  /** The subtask lines a card shows, one per subtask, as text. */
  List<String> cardSubtasks(int column, int card) {
    List<String> lines = new ArrayList<>();
    for (FormattedCharSequence line : cardViews[column][card].subtaskLines()) {
      lines.add(NotebookScreen.plain(line));
    }
    return lines;
  }

  /** Who a card shows it is given to: all the names of its tooltip. */
  List<String> cardPeople(int column, int card) {
    return cardViews[column][card].peopleNames().stream().map(NotebookScreen::plain).toList();
  }

  /** What a card shows after the faces of who has it: a name, "+N" or nothing. */
  String cardPeopleLabel(int column, int card) {
    return NotebookScreen.plain(cardViews[column][card].peopleLabel());
  }

  /** GUI position of the first face of who has a card. */
  int[] cardFace(int column, int card) {
    CardView view = cardViews[column][card];
    int inset = view.icon().isEmpty() ? 0 : ICON_SIZE + ICON_GAP;
    return new int[] {
      columnLeft(column) + CARD_INSET + CARD_PADDING + inset + FACE / 2,
      cardTopOnScreen(column, card) + CARD_PADDING + view.peopleLine() * LINE_HEIGHT + FACE / 2
    };
  }

  /** Who each subtask of a card shows it is given to, empty for nobody. */
  List<String> subtaskPeople(int column, int card) {
    List<String> names = new ArrayList<>();
    for (Team.Person person : cardViews[column][card].subtaskPeople()) {
      names.add(person == null ? "" : person.label().getString());
    }
    return names;
  }

  /** The line a live board's card shows while someone else edits it, or empty. */
  String cardEditor(int column, int card) {
    return NotebookScreen.plain(cardViews[column][card].editorLine());
  }

  /** The subtask progress a card shows ("2/5"), empty without subtasks. */
  String cardProgress(int column, int card) {
    return NotebookScreen.plain(cardViews[column][card].progress());
  }

  /** The place lines a card shows: name and coordinates, then distance or dimension; or none. */
  List<String> cardPlaceTexts(int column, int card) {
    CardView view = cardViews[column][card];
    if (view.place() == null) {
      return List.of();
    }
    return List.of(
        NotebookScreen.plain(view.placeLine()), NotebookScreen.plain(distance(column, card)));
  }

  /** GUI position of the middle of a card (the column scrolled to the top). */
  int[] cardCentre(int column, int card) {
    return new int[] {
      columnLeft(column) + COLUMN_WIDTH / 2,
      cardTopOnScreen(column, card) + layout.cardHeight(column, card) / 2
    };
  }

  /** GUI position of card {@code card}'s pin. */
  int[] cardPin(int column, int card) {
    return new int[] {
      pinLeft(columnLeft(column) + CARD_INSET) + PinIcon.SIZE / 2,
      cardTopOnScreen(column, card) + PIN_INSET + PinIcon.SIZE / 2
    };
  }
}
