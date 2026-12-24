package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.ScrollRange;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Chooses who a card or a subtask of a live board is given to: everyone on the board, one row each
 * (face and name), scrolled with the wheel. For a card, clicking a row ticks it or clears it, and
 * Done takes them; for a subtask, clicking a row picks that person, and "Nobody" takes it from
 * whoever had it. Escape or Cancel go back without a change.
 *
 * <p>Cost: rows are laid out once, when the picker opens; a frame draws only the rows in view.
 */
public final class PeoplePickerScreen extends PaperScreen {
  private static final int MAX_WIDTH = 220;
  private static final int MARGIN = 8;
  private static final int TITLE_Y = 8;
  private static final int LIST_TOP = 20;
  private static final int ROW_HEIGHT = 20;
  private static final int PADDING = 4;
  private static final int FACE_SIZE = 16;
  private static final int GAP = 4;
  private static final int BOX = 7;
  private static final int TICK_INSET = 2;
  private static final int FIELD_HEIGHT = 20;
  private static final int SCROLL_STEP = 16;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int NONE = -1;

  private static final Component NOBODY = Component.translatable("notebook.people.nobody");

  private final Screen back;
  private final List<Team.Person> people;
  private final boolean several;
  private final Set<UUID> chosen;
  private final Consumer<List<UUID>> onPick;
  private FormattedCharSequence[] names = new FormattedCharSequence[0];
  private int scroll;

  // List, set by init().
  private int left;
  private int right;
  private int listBottom;

  /**
   * @param back the card editor, shown again after any choice
   * @param several whether more than one can be chosen
   * @param chosen who has it now
   * @param onPick receives who has it from now on, empty for nobody
   */
  PeoplePickerScreen(
      Screen back,
      Team team,
      boolean several,
      Collection<UUID> chosen,
      Consumer<List<UUID>> onPick) {
    super(
        Component.translatable(
            several ? "notebook.people.pick.card" : "notebook.people.pick.subtask"));
    this.back = back;
    this.people = team.people();
    this.several = several;
    this.chosen = new LinkedHashSet<>(chosen);
    this.onPick = onPick;
  }

  @Override
  protected void init() {
    int panel = Math.min(width - MARGIN * 2, MAX_WIDTH);
    left = (width - panel) / 2;
    right = left + panel;
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    listBottom = buttonsY - GAP;
    int textWidth = right - SCROLL_BAR_THICKNESS - PADDING - nameLeft();
    names = new FormattedCharSequence[people.size()];
    for (int index = 0; index < names.length; index++) {
      names[index] = NotebookScreen.fit(font, people.get(index).label().getString(), textWidth);
    }
    scrollTo(scroll);
    Component accept = several ? CommonComponents.GUI_DONE : NOBODY;
    ButtonRow row = new ButtonRow(font, left, panel, accept, CommonComponents.GUI_CANCEL);
    addRenderableWidget(
        PaperButton.builder(accept, button -> pick(several ? List.copyOf(chosen) : List.of()))
            .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
            .build());
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(1), buttonsY, row.width(1), FIELD_HEIGHT)
            .build());
  }

  private int faceLeft() {
    return left + PADDING + (several ? BOX + GAP : 0);
  }

  private int nameLeft() {
    return faceLeft() + FACE_SIZE + GAP;
  }

  private void pick(List<UUID> ids) {
    onPick.accept(ids);
    onClose();
  }

  private void scrollTo(int next) {
    scroll = ScrollRange.clamp(next, people.size() * ROW_HEIGHT, listBottom - LIST_TOP);
  }

  private int rowAt(double x, double y) {
    if (x < left || x >= right || y < LIST_TOP || y >= listBottom) {
      return NONE;
    }
    int row = ((int) y - LIST_TOP + scroll) / ROW_HEIGHT;
    return row < people.size() ? row : NONE;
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
    UUID id = people.get(row).id();
    if (!several) {
      pick(List.of(id));
    } else if (!chosen.remove(id)) {
      chosen.add(id);
    }
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    scrollTo(scroll - (int) Math.round(scrollY * SCROLL_STEP));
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
    graphics.enableScissor(left, LIST_TOP, right, listBottom);
    int hovered = rowAt(mouseX, mouseY);
    for (int row = scroll / ROW_HEIGHT; row < names.length; row++) {
      int top = LIST_TOP + row * ROW_HEIGHT - scroll;
      if (top >= listBottom) {
        break;
      }
      extractRow(graphics, row, top, row == hovered);
    }
    graphics.disableScissor();
    int content = people.size() * ROW_HEIGHT;
    int view = listBottom - LIST_TOP;
    if (content > view) {
      int barHeight = Math.max(MARGIN, view * view / content);
      int barY = LIST_TOP + (view - barHeight) * scroll / (content - view);
      graphics.fill(
          right - SCROLL_BAR_THICKNESS, barY, right, barY + barHeight, BookLook.scrollBar());
    }
  }

  private void extractRow(GuiGraphicsExtractor graphics, int row, int top, boolean hovered) {
    Team.Person person = people.get(row);
    boolean has = chosen.contains(person.id());
    if (has) {
      graphics.fill(left, top, right, top + ROW_HEIGHT, BookLook.chosenWash());
    } else if (hovered) {
      graphics.fill(left, top, right, top + ROW_HEIGHT, BookLook.selectedWash());
    }
    if (several) {
      int x = left + PADDING;
      int y = top + (ROW_HEIGHT - BOX) / 2;
      graphics.outline(x, y, BOX, BOX, hovered ? BookLook.ink() : BookLook.iconInk());
      if (has) {
        graphics.fill(
            x + TICK_INSET,
            y + TICK_INSET,
            x + BOX - TICK_INSET,
            y + BOX - TICK_INSET,
            BookLook.greenInk());
      }
    }
    person.extractFace(graphics, faceLeft(), top + (ROW_HEIGHT - FACE_SIZE) / 2, FACE_SIZE);
    graphics.text(
        font,
        names[row],
        nameLeft(),
        top + (ROW_HEIGHT - font.lineHeight) / 2 + 1,
        BookLook.ink(),
        BookLook.textShadow());
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** The names listed, in order. */
  public List<String> shownNames() {
    return people.stream().map(person -> person.label().getString()).toList();
  }

  /** GUI position of the middle of a row (it must be scrolled into view). */
  public int[] rowCentre(int row) {
    return new int[] {(left + right) / 2, LIST_TOP + row * ROW_HEIGHT - scroll + ROW_HEIGHT / 2};
  }
}
