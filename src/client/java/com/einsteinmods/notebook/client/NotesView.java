package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.NoteBoard;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Occlusion;
import com.einsteinmods.notebook.core.Pin;
import com.einsteinmods.notebook.core.ScrollRange;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.core.StickyNote;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Notes section: the selected corkboard (there can be several, each with a name and an icon)
 * and its sticky notes, each where the player left it. "+ New note" adds one in view; clicking a
 * note edits it; dragging it past {@link #DRAG_THRESHOLD} moves it (and puts it on top of the
 * others). The board scrolls both ways (wheel; Shift or a sideways wheel for left-right; a trackpad
 * both at once) as far as its notes reach. Its background is vanilla's spruce planks texture, read
 * from the game's own resources (so resource packs apply), tiled and scrolled with the notes, and
 * tinted darker so the notes stand out.
 *
 * <p>Cost: notes are laid out when the notebook changes ({@link #refresh}: wrapped text, cached by
 * note identity, and position arrays). A frame walks those arrays once, skipping notes out of view
 * with four comparisons each, and draws only the visible ones, without allocating; each visible
 * note gets its own stratum so overlapping notes cover each other's text. Notes and text lines
 * wholly hidden under later notes are found on layout ({@link Occlusion}) and not drawn at all. The
 * background is one textured quad: its UVs run past the texture, which repeats (a texture without
 * {@code clamp} metadata gets a repeating sampler, {@code ReloadableTexture#setSampler}), as
 * vanilla's {@code Screen#extractMenuBackgroundTexture} tiles the menu background.
 */
final class NotesView implements SectionView {
  private static final int MARGIN = 6;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int SCROLL_STEP = 16;
  private static final int DRAG_THRESHOLD = 4;
  static final int NOTE_WIDTH = 96;
  private static final int NOTE_HEIGHT = 72;
  private static final int NOTE_PADDING = 4;
  private static final int BAND_HEIGHT = 4;
  private static final int LINE_HEIGHT = 10;
  private static final int MAX_LINES = (NOTE_HEIGHT - BAND_HEIGHT - NOTE_PADDING * 2) / LINE_HEIGHT;

  /** Text beyond this many characters never reaches the lines a note shows: not wrapped. */
  private static final int SHOWN_CHARS = 400;

  /**
   * New notes are laid in a short diagonal from the view's corner, so they do not hide each other.
   */
  private static final int NEW_NOTE_OFFSET = 8;

  private static final int NEW_NOTE_STEP = 12;
  private static final int NEW_NOTE_STEPS = 8;
  private static final int NONE = -1;

  private static final String ELLIPSIS = "…";
  static final int ALL_LINES = -1;

  private static final int OPAQUE = 0xFF000000;
  private static final int BYTE = 0xFF;
  private static final int RED_SHIFT = 16;
  private static final int GREEN_SHIFT = 8;
  private static final int SHADE_NUMERATOR = 3;
  private static final int SHADE_DENOMINATOR = 4;

  private static final List<NoteBoard> NOTHING_TO_DELETE = List.of(NoteBoard.FIRST);

  private final NotebookScreen screen;
  private final NotebookStore store;
  private final Font font;

  // What the corkboard allows now, set by refresh().
  private boolean editable;

  private FormattedCharSequence title = FormattedCharSequence.EMPTY;
  private ItemStack icon = ItemStack.EMPTY;

  // The notes, bottom to top, rebuilt by refresh().
  private int[] noteX = new int[0];
  private int[] noteY = new int[0];
  private int[] noteColor = new int[0];
  private int[] bandColor = new int[0];

  /** Which are pinned to the game screen. */
  private boolean[] notePinned = new boolean[0];

  private int[] textColor = new int[0];
  private NoteView[] noteViews = new NoteView[0];

  // What of each note is in sight under the later ones: its uncovered pieces (none: skip it) and a
  // bit per text line that is (unset: skip that line). Rebuilt by refreshOcclusion().
  private int[][] uncovered = new int[0][];
  private int[] shownLines = new int[0];
  private Map<StickyNote, NoteView> viewCache = new IdentityHashMap<>();
  private int contentWidth;
  private int contentHeight;
  private int scrollX;
  private int scrollY;

  // Corkboard area, set by init().
  private int areaLeft;
  private int areaRight;
  private int areaBottom;
  private int barBottom = NotebookScreen.TOP_BAR_HEIGHT;
  private int titleRight;
  private @Nullable Button shareButton;
  private @Nullable Button editButton;
  private @Nullable Button deleteButton;
  private @Nullable Button addButton;

  // A press on a note, and the drag it may become.
  private int pressNote = NONE;
  private double pressX;
  private double pressY;
  private int grabX;
  private int grabY;
  private boolean dragging;

  /**
   * A note's text wrapped to its width, at most {@link #MAX_LINES} lines, and each line's width.
   */
  private record NoteView(List<FormattedCharSequence> lines, int[] lineWidths) {}

  NotesView(NotebookScreen screen, NotebookStore store, Font font) {
    this.screen = screen;
    this.store = store;
    this.font = font;
  }

  @Override
  public void init(int left, int right, int bottom) {
    areaLeft = left;
    areaRight = right;
    areaBottom = bottom - MARGIN - SCROLL_BAR_THICKNESS;
    Toolbar toolbar = new Toolbar(font);
    // A copy only reads: sharing stays on in a read-only notebook.
    shareButton =
        toolbar.add(
            screen.addButton(
                ShareScreen.button(
                    screen::openChild, this::shareBoard, 0, 0, 0, Toolbar.BUTTON_HEIGHT)));
    editButton = button(toolbar, "notebook.board.edit", this::editBoard);
    deleteButton = button(toolbar, "notebook.board.delete", this::deleteBoard);
    addButton = button(toolbar, "notebook.note.add", this::addNote);
    barBottom = toolbar.layOut(left, right, BoardView.TITLE_ROOM);
    titleRight = toolbar.titleRight();
  }

  private Button button(Toolbar toolbar, String key, Runnable action) {
    return toolbar.add(
        screen.addButton(
            PaperButton.builder(Component.translatable(key), pressed -> action.run())
                .size(0, Toolbar.BUTTON_HEIGHT)
                .build()));
  }

  @Override
  public int top() {
    return barBottom;
  }

  /** The corkboard shown. */
  private NoteBoard corkboard() {
    return store.notebook().noteBoards().get(store.selectedNoteBoard());
  }

  /** A corkboard's name; the one every notebook starts with has none of its own: "Notes". */
  static String name(NoteBoard board) {
    return board.title().isEmpty() ? Section.NOTES.displayName().getString() : board.title();
  }

  /** Forgets the scroll offsets (another corkboard is shown). */
  void resetScroll() {
    scrollX = 0;
    scrollY = 0;
  }

  // ---------------------------------------------------------------------------------------------
  // Layout, rebuilt on every change (never per frame).

  @Override
  public void refresh() {
    editable = store.editable();
    NoteBoard board = corkboard();
    activate(addButton, editable && store.notebook().canAddNote(store.selectedNoteBoard()));
    activate(editButton, editable);
    // The one every notebook starts with is what deleting the last one leaves: nothing to delete.
    activate(deleteButton, editable && !store.notebook().noteBoards().equals(NOTHING_TO_DELETE));
    icon = Looks.icon(board.icon());
    title = screen.fit(name(board), titleRight - titleLeft());
    List<StickyNote> notes = board.notes();
    int count = notes.size();
    noteX = new int[count];
    noteY = new int[count];
    noteColor = new int[count];
    bandColor = new int[count];
    notePinned = new boolean[count];
    textColor = new int[count];
    noteViews = new NoteView[count];
    Map<StickyNote, NoteView> cache = new IdentityHashMap<>();
    int right = 0;
    int bottom = 0;
    for (int index = 0; index < count; index++) {
      StickyNote note = notes.get(index);
      noteX[index] = note.x();
      noteY[index] = note.y();
      noteColor[index] = Looks.color(note.color());
      bandColor[index] = darker(noteColor[index]);
      notePinned[index] = note.pin() != null;
      textColor[index] = Looks.textColorOn(note.color());
      NoteView view = viewCache.get(note);
      if (view == null) {
        view = noteView(note);
      }
      cache.put(note, view);
      noteViews[index] = view;
      right = Math.max(right, note.x() + NOTE_WIDTH);
      bottom = Math.max(bottom, note.y() + NOTE_HEIGHT);
    }
    viewCache = cache;
    // One note's room past the farthest note, so a note can always be pushed further.
    contentWidth = right + NOTE_WIDTH;
    contentHeight = bottom + NOTE_HEIGHT;
    scrollX = ScrollRange.clamp(scrollX, contentWidth, viewWidth());
    scrollY = ScrollRange.clamp(scrollY, contentHeight, viewHeight());
    refreshOcclusion(NONE);
  }

  private static void activate(@Nullable Button button, boolean active) {
    if (button != null) {
      button.active = active;
    }
  }

  private int titleLeft() {
    return icon.isEmpty() ? areaLeft : areaLeft + BoardView.TITLE_ICON_ROOM;
  }

  /**
   * Finds what later notes hide ({@link Occlusion}), leaving out {@code skip} (the note being
   * dragged, which no longer hides anything), so a frame skips hidden notes and hidden lines.
   */
  private void refreshOcclusion(int skip) {
    uncovered = Occlusion.uncovered(noteX, noteY, NOTE_WIDTH, NOTE_HEIGHT, skip);
    shownLines = new int[noteX.length];
    for (int note = 0; note < noteX.length; note++) {
      int[] widths = noteViews[note].lineWidths();
      int lineX = noteX[note] + NOTE_PADDING;
      int lineY = noteY[note] + BAND_HEIGHT + NOTE_PADDING;
      for (int line = 0; line < widths.length; line++) {
        int top = lineY + line * LINE_HEIGHT;
        if (Occlusion.intersects(
            uncovered[note], lineX, top, lineX + widths[line], top + font.lineHeight)) {
          shownLines[note] |= 1 << line;
        }
      }
    }
  }

  /** The note's colour three quarters as bright, for its top band. */
  static int darker(int color) {
    int red = (color >> RED_SHIFT & BYTE) * SHADE_NUMERATOR / SHADE_DENOMINATOR;
    int green = (color >> GREEN_SHIFT & BYTE) * SHADE_NUMERATOR / SHADE_DENOMINATOR;
    int blue = (color & BYTE) * SHADE_NUMERATOR / SHADE_DENOMINATOR;
    return OPAQUE | red << RED_SHIFT | green << GREEN_SHIFT | blue;
  }

  /**
   * Wraps a note's text to its width, keeping the lines that fit; when some text is left out, the
   * last line shown ends with an ellipsis.
   */
  static List<FormattedCharSequence> lines(Font font, String text, int most) {
    String shownText = NotebookLimits.cut(text, SHOWN_CHARS);
    int width = NOTE_WIDTH - NOTE_PADDING * 2;
    List<FormattedText> wrapped = font.getSplitter().splitLines(shownText, width, Style.EMPTY);
    int count = Math.min(wrapped.size(), most);
    boolean cut = wrapped.size() > most || shownText.length() < text.length();
    List<FormattedCharSequence> lines = new ArrayList<>(count);
    for (int line = 0; line < count; line++) {
      String content = wrapped.get(line).getString(SHOWN_CHARS);
      if (cut && line == count - 1) {
        content =
            font.plainSubstrByWidth(content, Math.max(0, width - font.width(ELLIPSIS))) + ELLIPSIS;
      }
      lines.add(Component.literal(content).getVisualOrderText());
    }
    return List.copyOf(lines);
  }

  private NoteView noteView(StickyNote note) {
    List<FormattedCharSequence> lines = lines(font, note.text(), MAX_LINES);
    return new NoteView(lines, lines.stream().mapToInt(font::width).toArray());
  }

  /** How tall a note that ends with its text is. */
  static int heightOf(int lines) {
    return BAND_HEIGHT + NOTE_PADDING * 2 + lines * LINE_HEIGHT;
  }

  private int viewWidth() {
    return areaRight - areaLeft;
  }

  private int viewHeight() {
    return areaBottom - barBottom;
  }

  @Override
  public @Nullable Component hint() {
    return editable && corkboard().notes().isEmpty()
        ? Component.translatable("notebook.note.none")
        : null;
  }

  // ---------------------------------------------------------------------------------------------
  // Changes.

  /** The notebook with the corkboard shown replaced. */
  private Notebook withCorkboard(NoteBoard next) {
    return store.notebook().withNoteBoardReplaced(store.selectedNoteBoard(), next);
  }

  private ShareScreen shareBoard() {
    NoteBoard board = corkboard();
    // Sent with the name it shows: whoever receives it has a "Notes" of their own.
    return new ShareScreen(
        screen, SharedContent.noteBoard(board.withLook(name(board), board.icon())));
  }

  private void editBoard() {
    NoteBoard board = corkboard();
    screen.openChild(
        TextPromptScreen.withIcon(
            screen,
            Component.translatable("notebook.note_board.edit.title"),
            name(board),
            board.icon(),
            (name, icon) -> {
              // The first one keeps following the game's language until it is given a name.
              boolean unnamed = board.title().isEmpty() && name.equals(name(board));
              store.update(withCorkboard(corkboard().withLook(unnamed ? "" : name, icon)));
            }));
  }

  /** Changes only the shown corkboard's icon. */
  void setIcon(String icon) {
    NoteBoard board = corkboard();
    store.update(withCorkboard(board.withLook(board.title(), icon)));
  }

  private void deleteBoard() {
    NoteBoard board = corkboard();
    int notes = board.notes().size();
    screen.confirm(
        Component.translatable("notebook.note_board.delete.title"),
        Component.translatable(
            NotebookScreen.plural("notebook.note_board.delete.message", notes), name(board), notes),
        () -> {
          // Found again, like a board: the notebook may have changed while this was asked.
          int index = store.notebook().indexOf(board);
          if (index != NONE) {
            store.update(store.notebook().withNoteBoardRemoved(index));
            store.selectNoteBoard(Math.max(0, index - 1));
            resetScroll();
          }
        });
  }

  private void addNote() {
    int board = store.selectedNoteBoard();
    if (!store.editable() || !store.notebook().canAddNote(board)) {
      return;
    }
    int step = corkboard().notes().size() % NEW_NOTE_STEPS * NEW_NOTE_STEP;
    int x = scrollX + NEW_NOTE_OFFSET + step;
    int y = scrollY + NEW_NOTE_OFFSET + step;
    screen.openChild(
        new NoteEditScreen(
            screen,
            new StickyNote("", StickyNote.DEFAULT_COLOR, x, y),
            note -> store.update(store.notebook().withNoteAdded(board, note)),
            null,
            true));
  }

  private void editNote(int index) {
    List<StickyNote> notes = corkboard().notes();
    if (index >= notes.size()) {
      return;
    }
    StickyNote note = notes.get(index);
    screen.openChild(
        new NoteEditScreen(
            screen, note, edited -> replace(note, edited), () -> remove(note), store.editable()));
  }

  private void togglePin(int index) {
    StickyNote note = corkboard().notes().get(index);
    Pin next = store.toggled(note.pin());
    if (next != note.pin()) {
      replace(note, note.withPin(next));
      screen.layOut();
    }
  }

  /** Replaces {@code note} wherever it is now (by identity), if it is still there. */
  private void replace(StickyNote note, StickyNote edited) {
    int index = indexOf(note);
    if (index != NONE) {
      store.update(withCorkboard(corkboard().withNoteReplaced(index, edited)));
    }
  }

  private void remove(StickyNote note) {
    int index = indexOf(note);
    if (index != NONE) {
      store.update(withCorkboard(corkboard().withNoteRemoved(index)));
    }
  }

  private int indexOf(StickyNote note) {
    List<StickyNote> notes = corkboard().notes();
    for (int index = 0; index < notes.size(); index++) {
      if (notes.get(index) == note) {
        return index;
      }
    }
    return NONE;
  }

  // ---------------------------------------------------------------------------------------------
  // Input.

  /** The topmost note under a GUI point, or {@link #NONE}. */
  private int noteAt(int x, int y) {
    if (x < areaLeft || x >= areaRight || y < barBottom || y >= areaBottom) {
      return NONE;
    }
    int contentX = x - areaLeft + scrollX;
    int contentY = y - barBottom + scrollY;
    for (int index = noteX.length - 1; index >= 0; index--) {
      if (contentX >= noteX[index]
          && contentX < noteX[index] + NOTE_WIDTH
          && contentY >= noteY[index]
          && contentY < noteY[index] + NOTE_HEIGHT) {
        return index;
      }
    }
    return NONE;
  }

  @Override
  public boolean mouseClicked(double x, double y) {
    int note = noteAt((int) x, (int) y);
    if (note == NONE) {
      return false;
    }
    if (!editable) {
      editNote(note); // Read-only: opened to read, never dragged.
      return true;
    }
    if (PinIcon.at(pinLeft(noteLeft(note)), noteTop(note), x, y)) {
      togglePin(note);
      return true;
    }
    pressNote = note;
    pressX = x;
    pressY = y;
    grabX = (int) x - noteLeft(note);
    grabY = (int) y - noteTop(note);
    dragging = false;
    return true;
  }

  @Override
  public boolean mouseDragged(double x, double y) {
    if (pressNote == NONE) {
      return false;
    }
    if (!dragging
        && Math.abs(x - pressX) < DRAG_THRESHOLD
        && Math.abs(y - pressY) < DRAG_THRESHOLD) {
      return true;
    }
    if (!dragging) {
      dragging = true;
      refreshOcclusion(pressNote);
    }
    return true;
  }

  @Override
  public boolean mouseReleased(double x, double y) {
    if (pressNote == NONE) {
      return false;
    }
    int note = pressNote;
    boolean dropped = dragging;
    cancelPress();
    if (!dropped) {
      editNote(note);
      return true;
    }
    int contentX = (int) x - grabX - areaLeft + scrollX;
    int contentY = (int) y - grabY - barBottom + scrollY;
    screen.updateNotebook(withCorkboard(corkboard().withNoteMoved(note, contentX, contentY)));
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double sideways, double upDown) {
    scrollX =
        ScrollRange.clamp(
            scrollX - (int) Math.round(sideways * SCROLL_STEP), contentWidth, viewWidth());
    scrollY =
        ScrollRange.clamp(
            scrollY - (int) Math.round(upDown * SCROLL_STEP), contentHeight, viewHeight());
    return true;
  }

  @Override
  public void cancelPress() {
    boolean wasDragging = dragging;
    pressNote = NONE;
    dragging = false;
    if (wasDragging) {
      refreshOcclusion(NONE);
    }
  }

  @Override
  public boolean dragging() {
    return dragging;
  }

  // ---------------------------------------------------------------------------------------------
  // Drawing: precomputed arrays only, no allocations.

  private int noteLeft(int note) {
    return areaLeft + noteX[note] - scrollX;
  }

  private int noteTop(int note) {
    return barBottom + noteY[note] - scrollY;
  }

  @Override
  public void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    if (!icon.isEmpty()) {
      graphics.item(icon, areaLeft, BoardView.TITLE_ICON_Y);
    }
    graphics.text(
        font, title, titleLeft(), BoardView.TITLE_Y, BookLook.ink(), BookLook.textShadow());
    int areaWidth = areaRight - areaLeft;
    int areaHeight = areaBottom - barBottom;
    BookLook.corkboard(graphics, areaLeft, barBottom, scrollX, scrollY, areaWidth, areaHeight);
    graphics.enableScissor(areaLeft, barBottom, areaRight, areaBottom);
    int hovered = noteAt(mouseX, mouseY);
    for (int note = 0; note < noteX.length; note++) {
      int left = noteLeft(note);
      int top = noteTop(note);
      if (left >= areaRight
          || left + NOTE_WIDTH <= areaLeft
          || top >= areaBottom
          || top + NOTE_HEIGHT <= barBottom) {
        continue;
      }
      if (!(dragging && note == pressNote) && uncovered[note].length > 0) {
        graphics.nextStratum();
        extractNote(graphics, note, left, top, note == hovered, shownLines[note]);
        extractPin(graphics, note, left, top, note == hovered && !dragging, mouseX, mouseY);
      }
    }
    graphics.disableScissor();
    int width = viewWidth();
    if (contentWidth > width) {
      int barWidth = Math.max(MARGIN, width * width / contentWidth);
      int barX = areaLeft + (width - barWidth) * scrollX / (contentWidth - width);
      graphics.fill(
          barX,
          areaBottom,
          barX + barWidth,
          areaBottom + SCROLL_BAR_THICKNESS,
          BookLook.scrollBar());
    }
    int height = viewHeight();
    if (contentHeight > height) {
      int barHeight = Math.max(MARGIN, height * height / contentHeight);
      int barY = barBottom + (height - barHeight) * scrollY / (contentHeight - height);
      graphics.fill(
          areaRight,
          barY,
          areaRight + SCROLL_BAR_THICKNESS,
          barY + barHeight,
          BookLook.scrollBar());
    }
  }

  /**
   * @param lines a bit per text line to draw (the others are hidden under later notes)
   */
  private void extractNote(
      GuiGraphicsExtractor graphics, int note, int left, int top, boolean hovered, int lines) {
    extractNote(
        graphics,
        font,
        left,
        top,
        NOTE_HEIGHT,
        noteColor[note],
        bandColor[note],
        textColor[note],
        noteViews[note].lines(),
        lines,
        hovered,
        false);
  }

  private void extractPin(
      GuiGraphicsExtractor graphics,
      int note,
      int left,
      int top,
      boolean hovered,
      int mouseX,
      int mouseY) {
    if (hovered && store.editable()) {
      PinIcon.extractHovered(graphics, font, pinLeft(left), top, notePinned[note], mouseX, mouseY);
    } else if (notePinned[note]) {
      PinIcon.extract(graphics, pinLeft(left), top);
    }
  }

  private static int pinLeft(int noteLeft) {
    return noteLeft + NOTE_WIDTH - PinIcon.SIZE;
  }

  static void extractNote(
      GuiGraphicsExtractor graphics,
      Font font,
      int left,
      int top,
      int height,
      int color,
      int band,
      int ink,
      List<FormattedCharSequence> text,
      int lines,
      boolean hovered,
      boolean clear) {
    int right = left + NOTE_WIDTH;
    if (!clear) { // It would show through the paper.
      graphics.fill(left + 1, top + 2, right + 1, top + height + 2, BookLook.shadow());
    }
    graphics.fill(left, top + BAND_HEIGHT, right, top + height, BookLook.paper(color, clear));
    graphics.fill(left, top, right, top + BAND_HEIGHT, BookLook.paper(band, clear));
    BookLook.noteCorner(graphics, right, top + height, clear);
    if (hovered) {
      graphics.outline(left, top, NOTE_WIDTH, height, BookLook.ink());
    }
    int textY = top + BAND_HEIGHT + NOTE_PADDING;
    for (int line = 0; line < text.size(); line++) {
      if ((lines & 1 << line) != 0) {
        graphics.text(font, text.get(line), left + NOTE_PADDING, textY, ink, false);
      }
      textY += LINE_HEIGHT;
    }
  }

  @Override
  public void extractDragged(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    if (pressNote != NONE) {
      extractNote(graphics, pressNote, mouseX - grabX, mouseY - grabY, true, ALL_LINES);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** GUI position of the corkboard's Share button. */
  int[] shareButton() {
    Button button = Objects.requireNonNull(shareButton);
    return new int[] {
      button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2
    };
  }

  /** GUI position of the middle of note {@code note} (bottom to top order). */
  int[] noteCentre(int note) {
    return new int[] {noteLeft(note) + NOTE_WIDTH / 2, noteTop(note) + NOTE_HEIGHT / 2};
  }

  /** GUI position of note {@code note}'s pin. */
  int[] notePin(int note) {
    return new int[] {pinLeft(noteLeft(note)) + PinIcon.SIZE / 2, noteTop(note) + PinIcon.SIZE / 2};
  }
}
