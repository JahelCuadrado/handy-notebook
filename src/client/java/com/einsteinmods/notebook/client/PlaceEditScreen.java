package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.ButtonFlow;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.SharedContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Edits one place, or writes a new one: name, X, Y and Z (whole numbers, kept within the world
 * border), dimension, "My position" (fills X, Y, Z and the dimension from where the player stands),
 * icon (opens the {@link ItemPickerScreen}; labelled "Icon", a faded compass while there is none)
 * and colour; for an existing place, writing it in the chat ({@link PlaceChat}); then Save, Cancel
 * and, for an existing place, Delete after a confirmation (cards linked to it stay, without the
 * place).
 *
 * <p>Save is only active with a name and three valid coordinates; a coordinate that is not a whole
 * number turns red. Enter saves from the name box. What was typed survives the item picker, the
 * delete confirmation and window resizes (kept in fields, not only in the widgets, which are
 * rebuilt).
 */
public final class PlaceEditScreen extends PaperScreen {
  private static final int MAX_WIDTH = 300;
  private static final int MARGIN = 8;
  private static final int FIELD_HEIGHT = 20;
  private static final int FIELD_GAP = 4;
  private static final int TITLE_Y = 8;
  private static final int TOP = 22;
  private static final int LABEL_GAP = 11;
  private static final int SECTION_GAP = 6;
  private static final int AXES = 3;

  private static final Component NAME_LABEL = Component.translatable("notebook.place.name");
  private static final Component DIMENSION = Component.translatable("notebook.place.dimension");
  private static final Component MY_POSITION = Component.translatable("notebook.place.my_position");
  private static final Component ICON = Component.translatable("notebook.card.icon");

  /** Shown faded in the icon button while the place has no icon (only a look: none is saved). */
  private static final ItemStack ICON_PLACEHOLDER = new ItemStack(Items.COMPASS);

  private static final Component NO_COLOR = Component.translatable("notebook.color.none");
  private static final Component SAVE = Component.translatable("notebook.save");
  private static final Component DELETE = Component.translatable("notebook.place.delete");
  private static final Component CHAT_SELF = Component.translatable("notebook.place.chat.self");
  private static final Component CHAT_ALL = Component.translatable("notebook.place.chat.all");
  private static final Component[] AXIS_NAMES = {
    Component.literal("X"), Component.literal("Y"), Component.literal("Z")
  };
  private static final List<String> VANILLA_DIMENSIONS =
      List.of(Place.OVERWORLD, Place.NETHER, Place.END);

  private final Screen back;
  private final boolean editable;
  private final @Nullable Place initial;
  private final Consumer<Place> onSave;
  private final @Nullable Runnable onDelete;
  private final boolean shared;
  private final List<String> dimensions;
  private final List<ColorSwatch> swatches = new ArrayList<>();
  private final EditBox[] axisBoxes = new EditBox[AXES];
  private final String[] axisTexts = new String[AXES];
  private String placeName;
  private String placeDimension;
  private String placeIcon;
  private @Nullable Dye placeColor;
  private @Nullable EditBox nameBox;
  private @Nullable Button dimensionButton;
  private @Nullable Button saveButton;
  private @Nullable Button backButton;
  private @Nullable Button shareButton;
  private @Nullable Button chatSelfButton;
  private @Nullable Button chatAllButton;

  /** Told to everyone once per visit: a second click would only repeat the line. */
  private boolean toldAll;

  private int left;
  private int[] axisWidths = new int[AXES];
  private int axisLabelY;
  private int panel;

  /**
   * @param back the notebook, shown again after any button
   * @param initial the place edited, or null for a new one
   * @param onSave receives the place as saved (a new one with a new id)
   * @param onDelete deletes the edited place (null for a new one: no Delete button)
   * @param editable false to only show the place (a read-only notebook): nothing can change and
   *     there is only a Back button
   * @param shared whether it is a place of a list shared in real time: deleted for everyone
   */
  PlaceEditScreen(
      Screen back,
      @Nullable Place initial,
      Consumer<Place> onSave,
      @Nullable Runnable onDelete,
      boolean editable,
      boolean shared) {
    super(
        Component.translatable(
            !editable
                ? "notebook.place.view.title"
                : initial == null ? "notebook.place.new.title" : "notebook.place.edit.title"));
    this.back = back;
    this.editable = editable;
    this.shared = shared;
    this.initial = initial;
    this.onSave = onSave;
    this.onDelete = onDelete;
    PlayerSpot spot = new PlayerSpot();
    spot.update();
    this.placeName = initial == null ? "" : initial.name();
    this.placeDimension =
        initial != null ? initial.dimension() : spot.present() ? spot.dimension() : Place.OVERWORLD;
    this.placeIcon = initial == null ? "" : initial.icon();
    this.placeColor = initial == null ? null : initial.color();
    axisTexts[0] = initial == null ? "" : Integer.toString(initial.x());
    axisTexts[1] = initial == null ? "" : Integer.toString(initial.y());
    axisTexts[2] = initial == null ? "" : Integer.toString(initial.z());
    // Vanilla's three, then the place's own and the player's if they are modded dimensions.
    List<String> choices = new ArrayList<>(VANILLA_DIMENSIONS);
    for (String dimension : List.of(placeDimension, spot.dimension())) {
      if (!dimension.isEmpty() && !choices.contains(dimension)) {
        choices.add(dimension);
      }
    }
    this.dimensions = List.copyOf(choices);
  }

  /** The next dimension, or the one before with Shift, as vanilla's {@code CycleButton#onPress}. */
  private void nextDimension() {
    int step = minecraft.hasShiftDown() ? -1 : 1;
    int next = dimensions.indexOf(placeDimension) + step;
    placeDimension = dimensions.get(Math.floorMod(next, dimensions.size()));
    showDimension();
  }

  /** Names the dimension on its button: a modded one's id cut so the whole text fits. */
  private void showDimension() {
    Button button = dimensionButton;
    if (button == null) {
      return;
    }
    Component name = Looks.dimension(placeDimension);
    int room =
        button.getWidth()
            - Toolbar.width(font, CommonComponents.optionNameValue(DIMENSION, Component.empty()));
    button.setMessage(
        CommonComponents.optionNameValue(
            DIMENSION, Component.literal(Toolbar.cut(font, name.getString(), room))));
    button.setTooltip(Tooltip.create(name));
  }

  @Override
  protected void init() {
    panel = Math.min(width - MARGIN * 2, MAX_WIDTH);
    left = (width - panel) / 2;
    int y = TOP + LABEL_GAP;
    addRenderableWidget(
        new ItemIconButton(
            left, y, Looks.icon(placeIcon), ICON_PLACEHOLDER, ICON, button -> pickIcon()));
    int nameX = left + ItemIconButton.SIZE + FIELD_GAP;
    EditBox name = new PaperField(font, nameX, y, left + panel - nameX, FIELD_HEIGHT, NAME_LABEL);
    name.setMaxLength(NotebookLimits.MAX_TITLE_LENGTH);
    name.setValue(placeName);
    nameBox = addRenderableWidget(name);

    y += FIELD_HEIGHT + SECTION_GAP;
    axisLabelY = y;
    y += LABEL_GAP;
    axisWidths = ButtonFlow.across(new int[AXES], panel, FIELD_GAP);
    int axisX = left;
    for (int axis = 0; axis < AXES; axis++) {
      int index = axis;
      EditBox box =
          new PaperField(font, axisX, y, axisWidths[axis], FIELD_HEIGHT, AXIS_NAMES[axis]);
      box.setMaxLength(NotebookLimits.MAX_COORDINATE_LENGTH);
      box.setValue(axisTexts[axis]);
      box.setResponder(typed -> axisTyped(index, typed));
      axisBoxes[axis] = addRenderableWidget(box);
      axisX += axisWidths[axis] + FIELD_GAP;
    }

    y += FIELD_HEIGHT + FIELD_GAP;
    int half = (panel - FIELD_GAP) / 2;
    dimensionButton =
        addRenderableWidget(
            PaperButton.builder(DIMENSION, button -> nextDimension())
                .bounds(left, y, half, FIELD_HEIGHT)
                .build());
    showDimension();
    Button here =
        addRenderableWidget(
            PaperButton.builder(MY_POSITION, button -> fillMyPosition())
                .bounds(left + half + FIELD_GAP, y, panel - half - FIELD_GAP, FIELD_HEIGHT)
                .build());
    here.active = minecraft.player != null;

    y += FIELD_HEIGHT + FIELD_GAP;
    swatches.clear();
    for (ColorSwatch each : ColorSwatch.strip(left, y, panel, NO_COLOR, this::choose)) {
      swatches.add(addRenderableWidget(each));
    }
    choose(placeColor);
    if (initial != null) {
      initChatButtons(y + ColorSwatch.stripHeight(panel, true) + SECTION_GAP);
    }

    initButtons(height - MARGIN - FIELD_HEIGHT);
    name.setResponder(this::nameTyped);
    nameTyped(placeName);
    for (int axis = 0; axis < AXES; axis++) {
      axisTyped(axis, axisTexts[axis]);
    }
    lockIfReadOnly();
  }

  /** Writing the place in the chat: only for this player, or as their message to everyone. */
  private void initChatButtons(int y) {
    ButtonRow row = new ButtonRow(font, left, panel, CHAT_SELF, CHAT_ALL);
    chatSelfButton =
        addRenderableWidget(
            PaperButton.builder(CHAT_SELF, button -> PlaceChat.toSelf(minecraft, typedPlace()))
                .bounds(row.x(0), y, row.width(0), FIELD_HEIGHT)
                .build());
    chatAllButton =
        addRenderableWidget(
            PaperButton.builder(
                    CHAT_ALL,
                    button -> {
                      toldAll = true;
                      updateSave();
                      PlaceChat.toAll(minecraft, typedPlace());
                    })
                .bounds(row.x(1), y, row.width(1), FIELD_HEIGHT)
                .build());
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
    ButtonRow row = new ButtonRow(font, left, panel, texts.toArray(new Component[0]));
    if (!editable) {
      backButton =
          addRenderableWidget(
              PaperButton.builder(CommonComponents.GUI_BACK, button -> onClose())
                  .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
                  .build());
      if (shareable) {
        addShareButton(row.x(1), buttonsY, row.width(1));
      }
      return;
    }
    saveButton =
        addRenderableWidget(
            PaperButton.builder(SAVE, button -> save())
                .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
                .build());
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(1), buttonsY, row.width(1), FIELD_HEIGHT)
            .build());
    int next = 2;
    if (shareable) {
      addShareButton(row.x(next), buttonsY, row.width(next));
      next++;
    }
    if (onDelete != null) {
      addRenderableWidget(
          PaperButton.builder(DELETE, button -> confirmDelete())
              .bounds(row.x(next), buttonsY, row.width(next), FIELD_HEIGHT)
              .build());
    }
  }

  /**
   * Shares the place as it is on screen (saved or not); also in a read-only notebook (sharing only
   * reads).
   */
  private void addShareButton(int x, int y, int buttonWidth) {
    shareButton =
        addRenderableWidget(
            ShareScreen.button(
                minecraft.gui::setScreen,
                () -> new ShareScreen(this, SharedContent.place(typedPlace())),
                x,
                y,
                buttonWidth,
                FIELD_HEIGHT));
  }

  /**
   * In a read-only notebook every control but Back goes inactive and text boxes stop taking edits
   * (they can still be selected and copied).
   */
  private void lockIfReadOnly() {
    if (editable) {
      return;
    }
    for (GuiEventListener child : children()) {
      if (child instanceof EditBox box) {
        box.setEditable(false);
      } else if (child instanceof AbstractWidget widget
          && child != backButton
          && child != shareButton
          && child != chatSelfButton
          && child != chatAllButton) {
        widget.active = false;
      }
    }
  }

  @Override
  protected void setInitialFocus() {
    EditBox name = nameBox;
    if (name != null) {
      setInitialFocus(name);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Changes (kept in fields; widgets are rebuilt from them).

  private void nameTyped(String typed) {
    placeName = typed;
    updateSave();
  }

  private void axisTyped(int axis, String typed) {
    axisTexts[axis] = typed;
    EditBox box = axisBoxes[axis];
    if (box != null) {
      box.setTextColor(
          NotebookLimits.typedCoordinate(typed).isPresent() || typed.isEmpty()
              ? BookLook.ink()
              : BookLook.redInk());
    }
    updateSave();
  }

  private void updateSave() {
    Button save = saveButton;
    if (save != null) {
      save.active = canSave();
    }
    Button share = shareButton;
    if (share != null) {
      share.active = ShareScreen.available() && complete();
    }
    Button chatSelf = chatSelfButton;
    if (chatSelf != null) {
      chatSelf.active = minecraft.player != null && complete();
    }
    Button chatAll = chatAllButton;
    if (chatAll != null) {
      chatAll.active = minecraft.player != null && !toldAll && complete();
    }
  }

  /** Fills X, Y, Z and the dimension from the block the player stands in. */
  private void fillMyPosition() {
    if (!editable) {
      return;
    }
    PlayerSpot spot = new PlayerSpot();
    spot.update();
    if (!spot.present()) {
      return;
    }
    int[] values = {spot.x(), spot.y(), spot.z()};
    for (int axis = 0; axis < AXES; axis++) {
      EditBox box = axisBoxes[axis];
      if (box != null) {
        box.setValue(Integer.toString(values[axis]));
      }
    }
    placeDimension = spot.dimension();
    showDimension();
  }

  private void choose(@Nullable Dye dye) {
    placeColor = dye;
    for (ColorSwatch swatch : swatches) {
      swatch.setChosen(swatch.dye() == dye);
    }
  }

  private void pickIcon() {
    minecraft.gui.setScreen(new ItemPickerScreen(this, id -> placeIcon = id));
  }

  private boolean canSave() {
    return editable && complete();
  }

  /** Whether it has a name and three valid coordinates. */
  private boolean complete() {
    if (NotebookLimits.title(placeName).isEmpty()) {
      return false;
    }
    for (String typed : axisTexts) {
      if (NotebookLimits.typedCoordinate(typed).isEmpty()) {
        return false;
      }
    }
    return true;
  }

  private void save() {
    if (!canSave()) {
      return;
    }
    onSave.accept(typedPlace());
    onClose();
  }

  /** The place as it is on screen (a new one with a new id); only when {@link #complete}. */
  private Place typedPlace() {
    int[] values = new int[AXES];
    for (int axis = 0; axis < AXES; axis++) {
      OptionalInt value = NotebookLimits.typedCoordinate(axisTexts[axis]);
      values[axis] = value.orElse(0);
    }
    Place edited = initial;
    return new Place(
        edited == null ? Place.newId() : edited.id(),
        placeName,
        values[0],
        values[1],
        values[2],
        placeDimension,
        placeIcon,
        placeColor);
  }

  private void confirmDelete() {
    Runnable delete = onDelete;
    if (delete == null) {
      return;
    }
    // The place as stored, not the name typed since: that is what will be deleted.
    Place stored = initial;
    minecraft.gui.setScreen(
        new PaperConfirmScreen(
            confirmed -> {
              if (confirmed) {
                delete.run();
                onClose();
              } else {
                minecraft.gui.setScreen(this);
              }
            },
            Component.translatable("notebook.place.delete.title"),
            Component.translatable(
                shared ? "notebook.place.delete.message.places" : "notebook.place.delete.message",
                stored == null ? "" : stored.name())));
  }

  // ---------------------------------------------------------------------------------------------
  // Input and drawing.

  /** Enter saves from the name box; a read-only place lets through only moving and copying. */
  @Override
  public boolean keyPressed(KeyEvent event) {
    if (!editable && !ReadOnlyInput.onlyReads(event)) {
      return true;
    }
    EditBox name = nameBox;
    if (event.isConfirmation() && name != null && getFocused() == name) {
      save();
      return true;
    }
    return super.keyPressed(event);
  }

  /** A read-only place takes no typed text. */
  @Override
  public boolean charTyped(CharacterEvent event) {
    return !editable || super.charTyped(event);
  }

  @Override
  public void onClose() {
    minecraft.gui.setScreen(back);
  }

  @Override
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    BookLook.centred(graphics, font, title, width / 2, TITLE_Y, BookLook.titleInk());
    graphics.text(font, NAME_LABEL, left, TOP, BookLook.fadedInk(), BookLook.textShadow());
    for (int axis = 0; axis < AXES; axis++) {
      graphics.text(
          font,
          AXIS_NAMES[axis],
          axisBoxes[axis].getX(),
          axisLabelY,
          BookLook.fadedInk(),
          BookLook.textShadow());
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** The coordinates as typed now, X, Y and Z. */
  public List<String> typedCoordinates() {
    return List.of(axisTexts);
  }

  /** GUI position of the dimension's button. */
  public int[] dimensionCentre() {
    Button button = Objects.requireNonNull(dimensionButton);
    return new int[] {
      button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2
    };
  }

  /** The dimension chosen now. */
  public String chosenDimension() {
    return placeDimension;
  }
}
