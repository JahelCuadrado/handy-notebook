package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.ScrollRange;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * Chooses the place a card links to: the notebook's places, one row each (icon, name, coordinates
 * and dimension), scrolled with the wheel. Clicking a row picks it; "No place" removes the link;
 * Escape or Cancel go back without a change.
 *
 * <p>Cost: rows are laid out once, when the picker opens; a frame draws only the rows in view.
 */
public final class PlacePickerScreen extends PaperScreen {
  private static final int MAX_WIDTH = 300;
  private static final int MARGIN = 8;
  private static final int TITLE_Y = 8;
  private static final int LIST_TOP = 20;
  private static final int ROW_HEIGHT = 24;
  private static final int PADDING = 4;
  private static final int ICON_SIZE = 16;
  private static final int ICON_GAP = 4;
  private static final int LINE_HEIGHT = 10;
  private static final int FIELD_HEIGHT = 20;
  private static final int BUTTON_GAP = 4;
  private static final int SCROLL_STEP = 16;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int NONE = -1;
  private static final String NO_PLACE = "";

  private static final Component NONE_LABEL = Component.translatable("notebook.card.place.none");
  private static final Component EMPTY = Component.translatable("notebook.place.pick.empty");

  private final Screen back;
  private final List<Place> places;
  private final String chosen;
  private final Consumer<String> onPick;

  /** Whether "no place" can be chosen. */
  private final boolean mayUnlink;

  private final ItemStack[] icons;
  private FormattedCharSequence[] names = new FormattedCharSequence[0];
  private FormattedCharSequence[] positions = new FormattedCharSequence[0];
  private int scroll;

  // List, set by init().
  private int left;
  private int right;
  private int listBottom;

  /**
   * @param back the card editor, shown again after any choice
   * @param places the notebook's places
   * @param chosen the id the card links to now (shown highlighted), empty for none
   * @param onPick receives the chosen place's id, or an empty string for no place
   */
  PlacePickerScreen(Screen back, List<Place> places, String chosen, Consumer<String> onPick) {
    this(back, Component.translatable("notebook.place.pick.title"), places, chosen, true, onPick);
  }

  /** Chooses one of the player's places to copy to a shared list. */
  static PlacePickerScreen toCopy(Screen back, List<Place> places, Consumer<String> onPick) {
    return new PlacePickerScreen(
        back, Component.translatable("notebook.place.copy.title"), places, NO_PLACE, false, onPick);
  }

  private PlacePickerScreen(
      Screen back,
      Component title,
      List<Place> places,
      String chosen,
      boolean mayUnlink,
      Consumer<String> onPick) {
    super(title);
    this.mayUnlink = mayUnlink;
    this.back = back;
    this.places = List.copyOf(places);
    this.chosen = chosen;
    this.onPick = onPick;
    this.icons = new ItemStack[this.places.size()];
    for (int index = 0; index < icons.length; index++) {
      icons[index] = Looks.icon(this.places.get(index).icon());
    }
  }

  @Override
  protected void init() {
    int panel = Math.min(width - MARGIN * 2, MAX_WIDTH);
    left = (width - panel) / 2;
    right = left + panel;
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    listBottom = buttonsY - BUTTON_GAP;
    int textWidth = panel - PADDING * 2 - ICON_SIZE - ICON_GAP - SCROLL_BAR_THICKNESS;
    names = new FormattedCharSequence[places.size()];
    positions = new FormattedCharSequence[places.size()];
    for (int index = 0; index < names.length; index++) {
      Place place = places.get(index);
      names[index] = NotebookScreen.fit(font, place.name(), textWidth);
      positions[index] = NotebookScreen.fit(font, Looks.position(place).getString(), textWidth);
    }
    scroll = ScrollRange.clamp(scroll, places.size() * ROW_HEIGHT, listBottom - LIST_TOP);
    ButtonRow row =
        mayUnlink
            ? new ButtonRow(font, left, panel, NONE_LABEL, CommonComponents.GUI_CANCEL)
            : new ButtonRow(font, left, panel, CommonComponents.GUI_CANCEL);
    if (mayUnlink) {
      addRenderableWidget(
          PaperButton.builder(NONE_LABEL, button -> pick(NO_PLACE))
              .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
              .build());
    }
    int last = mayUnlink ? 1 : 0;
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(last), buttonsY, row.width(last), FIELD_HEIGHT)
            .build());
  }

  private void pick(String id) {
    onPick.accept(id);
    onClose();
  }

  private int rowAt(double x, double y) {
    if (x < left || x >= right || y < LIST_TOP || y >= listBottom) {
      return NONE;
    }
    int row = ((int) y - LIST_TOP + scroll) / ROW_HEIGHT;
    return row < places.size() ? row : NONE;
  }

  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    if (super.mouseClicked(event, doubleClick)) {
      return true;
    }
    int row =
        event.button() == InputConstants.MOUSE_BUTTON_LEFT ? rowAt(event.x(), event.y()) : NONE;
    if (row == NONE) {
      return false;
    }
    pick(places.get(row).id());
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    scroll =
        ScrollRange.clamp(
            scroll - (int) Math.round(scrollY * SCROLL_STEP),
            places.size() * ROW_HEIGHT,
            listBottom - LIST_TOP);
    return true;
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
    graphics.fill(left, LIST_TOP, right, listBottom, BookLook.listWash());
    if (places.isEmpty()) {
      BookLook.centred(
          graphics,
          font,
          EMPTY,
          width / 2,
          (LIST_TOP + listBottom - font.lineHeight) / 2,
          BookLook.fadedInk());
      return;
    }
    graphics.enableScissor(left, LIST_TOP, right, listBottom);
    int hovered = rowAt(mouseX, mouseY);
    int textX = left + PADDING + ICON_SIZE + ICON_GAP;
    for (int row = scroll / ROW_HEIGHT; row < places.size(); row++) {
      int top = LIST_TOP + row * ROW_HEIGHT - scroll;
      if (top >= listBottom) {
        break;
      }
      if (places.get(row).id().equals(chosen)) {
        graphics.fill(left, top, right, top + ROW_HEIGHT, BookLook.chosenWash());
      } else if (row == hovered) {
        graphics.fill(left, top, right, top + ROW_HEIGHT, BookLook.selectedWash());
      }
      if (!icons[row].isEmpty()) {
        graphics.item(icons[row], left + PADDING, top + (ROW_HEIGHT - ICON_SIZE) / 2);
      }
      graphics.text(
          font, names[row], textX, top + PADDING / 2 + 1, BookLook.ink(), BookLook.textShadow());
      graphics.text(
          font,
          positions[row],
          textX,
          top + PADDING / 2 + 1 + LINE_HEIGHT,
          BookLook.fadedInk(),
          BookLook.textShadow());
    }
    graphics.disableScissor();
    int content = places.size() * ROW_HEIGHT;
    int view = listBottom - LIST_TOP;
    if (content > view) {
      int barHeight = Math.max(MARGIN, view * view / content);
      int barY = LIST_TOP + (view - barHeight) * scroll / (content - view);
      graphics.fill(
          right - SCROLL_BAR_THICKNESS, barY, right, barY + barHeight, BookLook.scrollBar());
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** GUI position of the middle of place {@code index}'s row (the list scrolled to the top). */
  public int[] rowCentre(int index) {
    return new int[] {(left + right) / 2, LIST_TOP + index * ROW_HEIGHT - scroll + ROW_HEIGHT / 2};
  }
}
