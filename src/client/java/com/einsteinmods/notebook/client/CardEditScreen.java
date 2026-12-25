package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.ScrollRange;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.core.Subtask;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Edits one card, or writes a new one. Left: title (one line), description (several lines), colour
 * (16 dyes or none), icon (opens the {@link ItemPickerScreen}), done and the place it links to
 * (opens the {@link PlacePickerScreen}; a link to a deleted place shows as none and is dropped on
 * save). Right: the subtasks, each with a tick, its text, up, down and delete, and "+ Add subtask";
 * the list scrolls with the wheel. On a live board, also who the card is given to, and a button per
 * subtask for who it is given to (both open the {@link PeoplePickerScreen}). Then Save, Cancel and,
 * for an existing card, Delete after a confirmation.
 *
 * <p>Save is only active with a title; Enter saves from the title box; blank subtasks are dropped
 * on save. What was typed survives the item picker, the delete confirmation, scrolling and window
 * resizes (kept in fields, not only in the widgets, which are rebuilt).
 *
 * <p>It closes when the card is saved, not before: on a live board the server answers, and while it
 * does only Cancel works. If it says no, the reason takes the title's place and the text stays.
 */
public final class CardEditScreen extends PaperScreen implements BoardSource.SaveAnswer {
  private static final int MAX_PANEL_WIDTH = 440;
  private static final int MARGIN = 8;
  private static final int COLUMN_GAP = 10;
  private static final int FIELD_HEIGHT = 20;
  private static final int TITLE_Y = 8;
  private static final int TOP = 22;
  private static final int LABEL_GAP = 11;
  private static final int SECTION_GAP = 4;
  private static final int MIN_TEXT_HEIGHT = 30;
  private static final int ROW_HEIGHT = 22;
  private static final int SMALL_BUTTON = 14;
  private static final int ROW_GAP = 2;
  private static final int NONE = -1;

  private static final Component TITLE_LABEL = Component.translatable("notebook.card.title");
  private static final Component TEXT_LABEL = Component.translatable("notebook.card.text");
  private static final Component DONE_LABEL = Component.translatable("notebook.card.done");
  private static final Component ICON = Component.translatable("notebook.card.icon");

  /** Shown faded in the icon button while the card has none (only a look: none is saved). */
  private static final ItemStack ICON_PLACEHOLDER = new ItemStack(Items.ITEM_FRAME);

  private static final Component PLACE = Component.translatable("notebook.card.place");
  private static final Component NO_PLACE = Component.translatable("notebook.card.place.none");
  private static final Component GIVE = Component.translatable("notebook.people.give");
  private static final String GIVEN_KEY = "notebook.people.given";
  private static final String NAME_SEPARATOR = ", ";
  private static final Component NO_COLOR = Component.translatable("notebook.color.none");
  private static final Component ADD_SUBTASK = Component.translatable("notebook.subtask.add");
  private static final Component SUBTASK = Component.translatable("notebook.subtask");
  private static final Component MOVE_UP = Component.translatable("notebook.subtask.up");
  private static final Component MOVE_DOWN = Component.translatable("notebook.subtask.down");
  private static final Component REMOVE = Component.translatable("notebook.subtask.delete");
  private static final Component UP_GLYPH = Component.literal("↑");
  private static final Component DOWN_GLYPH = Component.literal("↓");
  private static final Component DELETE_GLYPH = Component.literal("✕");
  private static final Component SAVING = Component.translatable("notebook.live.saving");
  private static final Component SAVE = Component.translatable("notebook.save");
  private static final Component DELETE = Component.translatable("notebook.card.delete");

  /** A subtask as typed so far (raw text: cleaned on save). */
  private static final class Draft {
    private String text;
    private boolean done;
    private @Nullable UUID person;

    private Draft(String text, boolean done, @Nullable UUID person) {
      this.text = text;
      this.done = done;
      this.person = person;
    }
  }

  private final Screen back;
  private final boolean editable;
  private final @Nullable Card initial;
  private @Nullable Button backButton;
  private @Nullable Button shareButton;
  private final BiConsumer<Card, BoardSource.SaveAnswer> onSave;
  private final @Nullable Runnable onDelete;
  private final Runnable onCancel;

  // Why the card can no longer be saved (a live board lost while editing), or null.
  private @Nullable Component stopped;

  // Why the last save was not taken, though it may be tried again, or null.
  private @Nullable Component refusal;

  // Saved, and the answer has not come yet.
  private boolean waiting;
  private @Nullable Button cancelButton;
  private @Nullable Button deleteButton;
  private String cardTitle;
  private String cardText;
  private boolean cardDone;
  private @Nullable Dye cardColor;
  private String cardIcon;
  private final List<Place> places;
  private String cardPlace;
  private final Team team;
  private List<UUID> cardPeople;
  private final List<Draft> drafts = new ArrayList<>();
  private final List<ColorSwatch> swatches = new ArrayList<>();
  private @Nullable EditBox titleBox;
  private @Nullable Button saveButton;

  // The subtask rows in view: all their widgets, and per row its box, tick and subtask.
  private final List<AbstractWidget> rowWidgets = new ArrayList<>();
  private final List<EditBox> subtaskBoxes = new ArrayList<>();
  private final List<PaperCheckbox> subtaskTicks = new ArrayList<>();
  private final List<Draft> rowDrafts = new ArrayList<>();
  private Component progress = Component.empty();
  private int subtaskScroll;

  // Layout, set by init().
  private int left;
  private int rightLeft;
  private int textTop;
  private int listTop;
  private int listBottom;
  private int visibleRows;
  private int leftWidth;
  private int rightWidth;
  private int addRowY;

  /**
   * A new card.
   *
   * @param back the notebook, shown again after any button
   * @param places the places offered to link the card to
   * @param team who it can be given to
   * @param onSave takes the card to save and answers this editor
   */
  static CardEditScreen forNew(
      Screen back, List<Place> places, Team team, BiConsumer<Card, BoardSource.SaveAnswer> onSave) {
    return new CardEditScreen(
        back,
        Component.translatable("notebook.card.new.title"),
        null,
        places,
        team,
        onSave,
        null,
        () -> {},
        true);
  }

  static CardEditScreen forCard(
      Screen back, List<Place> places, Team team, BoardSource.CardEditing editing) {
    return new CardEditScreen(
        back,
        Component.translatable("notebook.card.edit.title"),
        editing.card(),
        places,
        team,
        editing::save,
        editing::delete,
        editing::cancel,
        true);
  }

  /**
   * Only shows the card: nothing can change and there is only a Back button (and Share).
   *
   * @param editor who is editing it now, or empty
   */
  static CardEditScreen readOnly(
      Screen back, Card card, List<Place> places, Team team, String editor) {
    return new CardEditScreen(
        back,
        editor.isEmpty()
            ? Component.translatable("notebook.card.view.title")
            : Component.translatable("notebook.live.card.title", editor),
        card,
        places,
        team,
        (edited, answer) -> {},
        null,
        () -> {},
        false);
  }

  private CardEditScreen(
      Screen back,
      Component title,
      @Nullable Card initial,
      List<Place> places,
      Team team,
      BiConsumer<Card, BoardSource.SaveAnswer> onSave,
      @Nullable Runnable onDelete,
      Runnable onCancel,
      boolean editable) {
    super(title);
    this.onCancel = onCancel;
    this.editable = editable;
    this.back = back;
    this.initial = initial;
    this.onSave = onSave;
    this.onDelete = onDelete;
    this.cardTitle = initial == null ? "" : initial.title();
    this.cardText = initial == null ? "" : initial.text();
    this.cardDone = initial != null && initial.done();
    this.cardColor = initial == null ? null : initial.color();
    this.cardIcon = initial == null ? "" : initial.icon();
    this.places = List.copyOf(places);
    this.cardPlace = initial == null || place(initial.place()) == null ? "" : initial.place();
    this.team = team;
    // Whoever left the board is dropped, as a deleted place is.
    this.cardPeople =
        initial == null
            ? List.of()
            : team.among(initial.people()).stream().map(Team.Person::id).toList();
    if (initial != null) {
      for (Subtask subtask : initial.subtasks()) {
        Team.Person person = team.find(subtask.person());
        drafts.add(new Draft(subtask.text(), subtask.done(), person == null ? null : person.id()));
      }
    }
  }

  @Override
  protected void init() {
    // Two pages as wide, each split in two: every edge below is one of these.
    int page = (Math.min(width - MARGIN * 2, MAX_PANEL_WIDTH) - COLUMN_GAP) / 2;
    left = (width - page * 2 - COLUMN_GAP) / 2;
    leftWidth = page;
    rightLeft = left + page + COLUMN_GAP;
    rightWidth = page;
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    int lastRowY = buttonsY - SECTION_GAP - FIELD_HEIGHT;
    initLeft(lastRowY);
    initSubtasks(lastRowY);
    initButtons(buttonsY);
    titleTyped(cardTitle);
    updateProgress();
    lockIfReadOnly();
  }

  /**
   * In a read-only notebook every control but Back goes inactive and text boxes stop taking edits;
   * the description stays active so it can still be scrolled and read ({@link #keyPressed} and
   * {@link #charTyped} hold back the keys that would change it).
   */
  private void lockIfReadOnly() {
    if (editable) {
      return;
    }
    for (GuiEventListener child : children()) {
      if (child instanceof EditBox box) {
        box.setEditable(false);
      } else if (child instanceof AbstractWidget widget
          && !(child instanceof MultiLineEditBox)
          && child != backButton
          && child != shareButton) {
        widget.active = false;
      }
    }
  }

  private void initLeft(int lastRowY) {
    int titleY = TOP + LABEL_GAP;
    addRenderableWidget(
        new ItemIconButton(
            left, titleY, Looks.icon(cardIcon), ICON_PLACEHOLDER, ICON, button -> pickIcon()));
    int titleX = left + ItemIconButton.SIZE + ButtonRow.GAP;
    EditBox titleField =
        new PaperField(font, titleX, titleY, left + leftWidth - titleX, FIELD_HEIGHT, TITLE_LABEL);
    titleField.setMaxLength(NotebookLimits.MAX_TITLE_LENGTH);
    titleField.setValue(cardTitle);
    titleBox = addRenderableWidget(titleField);
    textTop = titleY + FIELD_HEIGHT + SECTION_GAP + LABEL_GAP;

    int swatch = ColorSwatch.stripHeight(leftWidth, true);
    int peopleY = lastRowY - SECTION_GAP - FIELD_HEIGHT;
    int swatchY = (team.isEmpty() ? lastRowY : peopleY) - SECTION_GAP - swatch;
    int textHeight = Math.max(MIN_TEXT_HEIGHT, swatchY - SECTION_GAP - textTop);
    MultiLineEditBox textField =
        MultiLineEditBox.builder()
            .setX(left)
            .setY(textTop)
            // Hides vanilla's "0/2000" counter, drawn under the box over the colour swatches; the
            // limit (setCharacterLimit) still applies (MultiLineEditBox#extractDecorations).
            .setShowDecorations(false)
            .setShowBackground(false)
            .setTextColor(BookLook.ink())
            .setTextShadow(false)
            .setCursorColor(BookLook.ink())
            .build(font, leftWidth, textHeight, TEXT_LABEL);
    textField.setCharacterLimit(NotebookLimits.MAX_TEXT_LENGTH);
    textField.setValue(cardText);
    textField.setValueListener(typed -> cardText = typed);
    addRenderableOnly(BookLook.fieldBehind(textField));
    addRenderableWidget(textField);

    swatches.clear();
    for (ColorSwatch each : ColorSwatch.strip(left, swatchY, leftWidth, NO_COLOR, this::choose)) {
      swatches.add(addRenderableWidget(each));
    }
    choose(cardColor);

    if (!team.isEmpty()) {
      addPeopleButton(peopleY);
    }
    int half = (leftWidth - ButtonRow.GAP) / 2;
    addRenderableWidget(
        new PaperCheckbox(
            font,
            left,
            lastRowY + (FIELD_HEIGHT - PaperCheckbox.SIZE) / 2,
            half,
            DONE_LABEL,
            cardDone,
            ticked -> cardDone = ticked));
    // As wide as the button under it.
    int placeX = left + leftWidth - half;
    Place linked = place(cardPlace);
    addRenderableWidget(
        PaperButton.builder(
                linked == null ? NO_PLACE : placeLabel(linked, half), button -> pickPlace())
            .bounds(placeX, lastRowY, half, FIELD_HEIGHT)
            .tooltip(Tooltip.create(PLACE))
            .build());
  }

  /** Who the card is given to, their names cut to the button and whole in its tooltip. */
  private void addPeopleButton(int y) {
    StringBuilder joined = new StringBuilder();
    for (Team.Person person : team.among(cardPeople)) {
      joined.append(joined.isEmpty() ? "" : NAME_SEPARATOR).append(person.label().getString());
    }
    String names = joined.toString();
    int room = leftWidth - Toolbar.width(font, Component.translatable(GIVEN_KEY, ""));
    addRenderableWidget(
        PaperButton.builder(
                names.isEmpty()
                    ? GIVE
                    : Component.translatable(GIVEN_KEY, Toolbar.cut(font, names, room)),
                button -> pickPeople())
            .bounds(left, y, leftWidth, FIELD_HEIGHT)
            .tooltip(
                Tooltip.create(names.isEmpty() ? GIVE : Component.translatable(GIVEN_KEY, names)))
            .build());
  }

  /** "Place: Base", its name cut so the whole text fits the button. */
  private Component placeLabel(Place linked, int buttonWidth) {
    String key = "notebook.card.place.linked";
    int room = buttonWidth - Toolbar.width(font, Component.translatable(key, ""));
    return Component.translatable(key, Toolbar.cut(font, linked.name(), room));
  }

  /** The place with this id among the notebook's, or null. */
  private @Nullable Place place(String id) {
    for (Place place : places) {
      if (place.id().equals(id)) {
        return place;
      }
    }
    return null;
  }

  private void initSubtasks(int lastRowY) {
    listTop = TOP + LABEL_GAP;
    listBottom = lastRowY - SECTION_GAP;
    visibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
    rowWidgets.clear();
    rowDrafts.clear();
    subtaskBoxes.clear();
    subtaskTicks.clear();
    addRowY = lastRowY;
    addSubtaskRows();
  }

  /** The small buttons after a subtask's text: up, down and delete, and on a live board who. */
  private int smallButtons() {
    return team.isEmpty() ? 3 : 4;
  }

  private int subtaskFieldWidth() {
    return rightWidth - PaperCheckbox.SIZE - ROW_GAP * 2 - SMALL_BUTTON * smallButtons();
  }

  /** Adds the widgets of the subtask rows in view (scrolled by {@link #subtaskScroll}). */
  private void addSubtaskRows() {
    subtaskScroll = ScrollRange.clamp(subtaskScroll, drafts.size(), visibleRows);
    int box = PaperCheckbox.SIZE;
    int fieldX = rightLeft + box + ROW_GAP;
    int fieldWidth = subtaskFieldWidth();
    int last = Math.min(drafts.size(), subtaskScroll + visibleRows);
    for (int index = subtaskScroll; index < last; index++) {
      Draft draft = drafts.get(index);
      int y = listTop + (index - subtaskScroll) * ROW_HEIGHT;
      int row = index;
      PaperCheckbox tick =
          addRow(
              new PaperCheckbox(
                  font,
                  rightLeft,
                  y + (FIELD_HEIGHT - box) / 2,
                  box,
                  Component.empty(),
                  draft.done,
                  ticked -> {
                    draft.done = ticked;
                    updateProgress();
                  }));
      tick.setTooltip(Tooltip.create(DONE_LABEL));
      subtaskTicks.add(tick);
      EditBox field = new PaperField(font, fieldX, y, fieldWidth, FIELD_HEIGHT, SUBTASK);
      field.setMaxLength(NotebookLimits.MAX_SUBTASK_LENGTH);
      field.setValue(draft.text);
      field.setResponder(typed -> draft.text = typed);
      subtaskBoxes.add(addRow(field));
      rowDrafts.add(draft);
      int buttonX = fieldX + fieldWidth + ROW_GAP;
      if (!team.isEmpty()) {
        Team.Person person = team.find(draft.person);
        addRow(
            new PersonButton(
                buttonX,
                y,
                SMALL_BUTTON,
                FIELD_HEIGHT,
                person,
                person == null ? GIVE : Component.translatable(GIVEN_KEY, person.label()),
                button -> pickPerson(draft)));
        buttonX += SMALL_BUTTON;
      }
      smallButton(buttonX, y, UP_GLYPH, MOVE_UP, row > 0, () -> moveSubtask(row, row - 1));
      smallButton(
          buttonX + SMALL_BUTTON,
          y,
          DOWN_GLYPH,
          MOVE_DOWN,
          row < drafts.size() - 1,
          () -> moveSubtask(row, row + 1));
      smallButton(
          buttonX + SMALL_BUTTON * 2, y, DELETE_GLYPH, REMOVE, true, () -> removeSubtask(row));
    }
    // Rebuilt with the rows: a button kept across its own press would take the focus back.
    Button add =
        addRow(
            PaperButton.builder(ADD_SUBTASK, button -> addSubtask())
                .bounds(rightLeft, addRowY, rightWidth, FIELD_HEIGHT)
                .build());
    add.active = drafts.size() < NotebookLimits.MAX_SUBTASKS;
  }

  private <T extends AbstractWidget> T addRow(T widget) {
    rowWidgets.add(widget);
    return addRenderableWidget(widget);
  }

  /**
   * Rebuilds only the subtask rows (after a scroll, add, move or delete), so the rest of the form
   * keeps its widgets: the title or description keeps focus and cursor. A focused subtask box keeps
   * focus and cursor too while its subtask stays in view; {@code focus}, when not null, is focused
   * instead (a new subtask).
   */
  private void refreshSubtasks(@Nullable Draft focus) {
    Draft focusedDraft = focus;
    int cursor = 0;
    if (focusedDraft == null) {
      int focused = subtaskBoxes.indexOf(getFocused());
      if (focused >= 0) {
        focusedDraft = rowDrafts.get(focused);
        cursor = subtaskBoxes.get(focused).getCursorPosition();
      }
    }
    for (AbstractWidget widget : rowWidgets) {
      removeWidget(widget);
    }
    rowWidgets.clear();
    rowDrafts.clear();
    subtaskBoxes.clear();
    subtaskTicks.clear();
    addSubtaskRows();
    lockIfReadOnly();
    int row = focusedDraft == null ? NONE : rowDrafts.indexOf(focusedDraft);
    if (row != NONE) {
      EditBox box = subtaskBoxes.get(row);
      setFocused(box);
      box.setCursorPosition(focus == null ? cursor : box.getValue().length());
    }
  }

  private void smallButton(
      int x, int y, Component glyph, Component name, boolean active, Runnable action) {
    Button button =
        addRow(
            PaperButton.builder(glyph, pressed -> action.run())
                .bounds(x, y, SMALL_BUTTON, FIELD_HEIGHT)
                .tooltip(Tooltip.create(name))
                .build());
    button.active = active;
  }

  private void initButtons(int buttonsY) {
    boolean shareable = initial != null;
    List<Component> texts = new ArrayList<>();
    texts.add(editable ? SAVE : CommonComponents.GUI_BACK);
    if (editable) {
      texts.add(CommonComponents.GUI_CANCEL);
    }
    if (shareable) {
      texts.add(ShareScreen.label());
    }
    if (editable && onDelete != null) {
      texts.add(DELETE);
    }
    // Half of them under each page.
    int split = (texts.size() + 1) / 2;
    Component[] all = texts.toArray(new Component[0]);
    ButtonRow under = new ButtonRow(font, left, leftWidth, Arrays.copyOf(all, split));
    ButtonRow underRight =
        new ButtonRow(font, rightLeft, rightWidth, Arrays.copyOfRange(all, split, all.length));
    int[] buttonX = new int[all.length];
    int[] buttonWidth = new int[all.length];
    for (int index = 0; index < all.length; index++) {
      ButtonRow half = index < split ? under : underRight;
      int at = index < split ? index : index - split;
      buttonX[index] = half.x(at);
      buttonWidth[index] = half.width(at);
    }
    if (!editable) {
      backButton =
          addRenderableWidget(
              PaperButton.builder(CommonComponents.GUI_BACK, button -> onClose())
                  .bounds(buttonX[0], buttonsY, buttonWidth[0], FIELD_HEIGHT)
                  .build());
      if (shareable) {
        addShareButton(buttonX[1], buttonsY, buttonWidth[1]);
      }
      return;
    }
    saveButton =
        addRenderableWidget(
            PaperButton.builder(SAVE, button -> save())
                .bounds(buttonX[0], buttonsY, buttonWidth[0], FIELD_HEIGHT)
                .build());
    cancelButton =
        addRenderableWidget(
            PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(buttonX[1], buttonsY, buttonWidth[1], FIELD_HEIGHT)
                .build());
    int next = 2;
    if (shareable) {
      addShareButton(buttonX[next], buttonsY, buttonWidth[next]);
      next++;
    }
    deleteButton = null;
    if (onDelete != null) {
      Button delete =
          addRenderableWidget(
              PaperButton.builder(DELETE, button -> confirmDelete())
                  .bounds(buttonX[next], buttonsY, buttonWidth[next], FIELD_HEIGHT)
                  .build());
      delete.active = stopped == null;
      deleteButton = delete;
    }
    EditBox title = titleBox;
    if (title != null) {
      title.setResponder(this::titleTyped);
    }
  }

  /**
   * Shares the card as it is on screen (saved or not), with the place it links to; also in a
   * read-only notebook (sharing only reads).
   */
  private void addShareButton(int x, int y, int buttonWidth) {
    shareButton =
        addRenderableWidget(
            ShareScreen.button(
                minecraft.gui::setScreen,
                () -> new ShareScreen(this, SharedContent.card(typedCard(), places)),
                x,
                y,
                buttonWidth,
                FIELD_HEIGHT));
  }

  @Override
  protected void setInitialFocus() {
    EditBox field = titleBox;
    if (field != null) {
      setInitialFocus(field);
    }
  }

  /**
   * Vanilla focuses a clicked button after its press ({@code ContainerEventHandler#mouseClicked});
   * a press that rebuilt the subtask rows (add, up, down, delete) removed that button, and focus
   * stays where {@link #refreshSubtasks} left it (the new subtask's box, or the field being typed
   * in).
   */
  @Override
  public void setFocused(@Nullable GuiEventListener focused) {
    if (focused == null || children().contains(focused)) {
      super.setFocused(focused);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Changes (kept in fields; widgets are rebuilt from them).

  private void titleTyped(String typed) {
    cardTitle = typed;
    Button save = saveButton;
    if (save != null) {
      save.active = canSave();
    }
    Button share = shareButton;
    if (share != null) {
      share.active = ShareScreen.available() && hasTitle();
    }
  }

  private void choose(@Nullable Dye dye) {
    cardColor = dye;
    for (ColorSwatch swatch : swatches) {
      swatch.setChosen(swatch.dye() == dye);
    }
  }

  private void pickIcon() {
    minecraft.gui.setScreen(new ItemPickerScreen(this, id -> cardIcon = id));
  }

  private void pickPlace() {
    minecraft.gui.setScreen(new PlacePickerScreen(this, places, cardPlace, id -> cardPlace = id));
  }

  private void pickPeople() {
    minecraft.gui.setScreen(
        new PeoplePickerScreen(this, team, true, cardPeople, ids -> cardPeople = ids));
  }

  private void pickPerson(Draft draft) {
    UUID person = draft.person;
    minecraft.gui.setScreen(
        new PeoplePickerScreen(
            this,
            team,
            false,
            person == null ? List.of() : List.of(person),
            ids -> draft.person = ids.isEmpty() ? null : ids.getFirst()));
  }

  private void addSubtask() {
    if (drafts.size() >= NotebookLimits.MAX_SUBTASKS) {
      return;
    }
    Draft added = new Draft("", false, null);
    drafts.add(added);
    subtaskScroll = Math.max(0, drafts.size() - visibleRows);
    refreshSubtasks(added);
    updateProgress();
  }

  private void moveSubtask(int from, int to) {
    drafts.add(to, drafts.remove(from));
    refreshSubtasks(null);
  }

  private void removeSubtask(int index) {
    drafts.remove(index);
    refreshSubtasks(null);
    updateProgress();
  }

  private void updateProgress() {
    int done = 0;
    for (Draft draft : drafts) {
      if (draft.done) {
        done++;
      }
    }
    progress =
        drafts.isEmpty()
            ? Component.translatable("notebook.subtasks")
            : Component.translatable("notebook.subtasks.progress", done, drafts.size());
  }

  private boolean canSave() {
    return editable && !waiting && stopped == null && hasTitle();
  }

  private boolean hasTitle() {
    return !NotebookLimits.title(cardTitle).isEmpty();
  }

  private void save() {
    if (!canSave()) {
      return;
    }
    waiting = true;
    refusal = null;
    onSave.accept(typedCard(), this);
  }

  @Override
  public void saved() {
    waiting = false;
    if (minecraft.gui.screen() == this) {
      minecraft.gui.setScreen(back);
    }
  }

  @Override
  public boolean refused(Component why, boolean canRetry) {
    waiting = false;
    if (canRetry) {
      refusal = why;
    } else if (stopped == null) {
      stopSaving(why);
    }
    return minecraft.gui.screen() == this;
  }

  /**
   * The board is no longer this player's to change: what was typed stays on screen, to be copied,
   * but cannot be saved.
   *
   * @param why shown in place of the title
   */
  void stopSaving(Component why) {
    stopped = why;
    Button save = saveButton;
    if (save != null) {
      save.active = false;
    }
    Button delete = deleteButton;
    if (delete != null) {
      delete.active = false;
    }
  }

  /** The card as it is on screen, without its blank subtasks. */
  private Card typedCard() {
    List<Subtask> subtasks = new ArrayList<>();
    for (Draft draft : drafts) {
      Subtask subtask = new Subtask(draft.text, draft.done, draft.person);
      if (!subtask.text().isEmpty()) {
        subtasks.add(subtask);
      }
    }
    return new Card(
        cardTitle,
        cardText,
        cardDone,
        cardColor,
        cardIcon,
        subtasks,
        cardPlace,
        cardPeople,
        initial == null ? null : initial.pin());
  }

  private void confirmDelete() {
    Runnable delete = onDelete;
    if (delete == null) {
      return;
    }
    minecraft.gui.setScreen(
        new PaperConfirmScreen(
            confirmed -> {
              if (confirmed && stopped == null) {
                delete.run();
                minecraft.gui.setScreen(back);
              } else {
                minecraft.gui.setScreen(this);
              }
            },
            Component.translatable("notebook.card.delete.title"),
            Component.translatable(
                "notebook.card.delete.message", NotebookLimits.title(cardTitle))));
  }

  // ---------------------------------------------------------------------------------------------
  // Input and drawing.

  /**
   * Enter saves only from the title box; elsewhere the focused widget handles it (a new line in the
   * description, the focused button pressed, the box ticked).
   */
  @Override
  public boolean keyPressed(KeyEvent event) {
    if (waiting ? !event.isEscape() : !editable && !ReadOnlyInput.onlyReads(event)) {
      return true;
    }
    EditBox field = titleBox;
    if (event.isConfirmation() && field != null && getFocused() == field) {
      save();
      return true;
    }
    return super.keyPressed(event);
  }

  /** A read-only card, or one being saved, takes no typed text. */
  @Override
  public boolean charTyped(CharacterEvent event) {
    return !editable || waiting || super.charTyped(event);
  }

  /** While the card is being saved only Cancel can be pressed. */
  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    Button cancel = cancelButton;
    if (waiting && (cancel == null || !cancel.isMouseOver(event.x(), event.y()))) {
      return true;
    }
    return super.mouseClicked(event, doubleClick);
  }

  /** The wheel over the subtasks scrolls them; elsewhere it goes to the widget under it. */
  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    if (x >= rightLeft && y >= listTop && y < listBottom && drafts.size() > visibleRows) {
      int next =
          ScrollRange.clamp(subtaskScroll - (int) Math.signum(scrollY), drafts.size(), visibleRows);
      if (next != subtaskScroll) {
        subtaskScroll = next;
        refreshSubtasks(null);
      }
      return true;
    }
    return super.mouseScrolled(x, y, scrollX, scrollY);
  }

  @Override
  public void onClose() {
    onCancel.run();
    minecraft.gui.setScreen(back);
  }

  @Override
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    Component why = stopped == null ? refusal : stopped;
    if (why == null) {
      Component shown = waiting ? SAVING : title;
      BookLook.centred(graphics, font, shown, width / 2, TITLE_Y, BookLook.titleInk());
    } else {
      BookLook.centred(graphics, font, why, width / 2, TITLE_Y, BookLook.redInk());
    }
    graphics.text(font, TITLE_LABEL, left, TOP, BookLook.fadedInk(), BookLook.textShadow());
    graphics.text(
        font, TEXT_LABEL, left, textTop - LABEL_GAP, BookLook.fadedInk(), BookLook.textShadow());
    graphics.text(font, progress, rightLeft, TOP, BookLook.fadedInk(), BookLook.textShadow());
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks: GUI positions of what a player clicks.

  /** Whether the card can no longer be saved because the board was lost. */
  public boolean savingStopped() {
    return stopped != null;
  }

  /** Why the last save was not taken, or null. */
  public @Nullable Component refusal() {
    return refusal;
  }

  /** The title as typed so far. */
  public String typedTitle() {
    return cardTitle;
  }

  /** GUI position of the middle of the swatch of {@code dye} (null: "no colour"). */
  public int[] swatchCentre(@Nullable Dye dye) {
    for (ColorSwatch swatch : swatches) {
      if (swatch.dye() == dye) {
        return new int[] {
          swatch.getX() + swatch.getWidth() / 2, swatch.getY() + swatch.getHeight() / 2
        };
      }
    }
    throw new IllegalStateException("no swatch for " + dye);
  }

  /** GUI position of the middle of the description box. */
  public int[] descriptionCentre() {
    return new int[] {left + LABEL_GAP, textTop + LABEL_GAP};
  }

  /** GUI position of subtask {@code index}'s "move up" button (it must be scrolled into view). */
  public int[] moveUpButton(int index) {
    int box = PaperCheckbox.SIZE;
    int fieldWidth = subtaskFieldWidth() + SMALL_BUTTON * (smallButtons() - 3);
    return new int[] {
      rightLeft + box + ROW_GAP * 2 + fieldWidth + SMALL_BUTTON / 2,
      listTop + (index - subtaskScroll) * ROW_HEIGHT + FIELD_HEIGHT / 2
    };
  }

  /** GUI position of subtask {@code index}'s tick (it must be scrolled into view). */
  public int[] subtaskTick(int index) {
    PaperCheckbox tick = subtaskTicks.get(index - subtaskScroll);
    int size = PaperCheckbox.SIZE;
    return new int[] {tick.getX() + size / 2, tick.getY() + size / 2};
  }

  /** GUI position of the button for who subtask {@code index} is given to (in view). */
  public int[] subtaskPerson(int index) {
    int[] text = subtaskTextStart(index);
    return new int[] {text[0] + subtaskFieldWidth() + ROW_GAP + SMALL_BUTTON / 2, text[1]};
  }

  /** GUI position of the first letter of subtask {@code index} (it must be scrolled into view). */
  public int[] subtaskTextStart(int index) {
    EditBox box = subtaskBoxes.get(index - subtaskScroll);
    return new int[] {box.getX() + 1, box.getY() + box.getHeight() / 2};
  }
}
