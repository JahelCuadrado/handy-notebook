package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.IconSearch;
import com.einsteinmods.notebook.core.ScrollRange;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Chooses a card's icon: every item of the game in a grid, narrowed by a search box (a piece of the
 * item's name or id). Clicking an item picks it; "No icon" clears the icon; Escape or Cancel go
 * back without a change.
 *
 * <p>Cost: the item list (one stack, name and id per item) is built once, when the picker opens;
 * each keystroke filters it in one pass ({@link IconSearch}); a frame draws only the visible rows.
 */
public final class ItemPickerScreen extends PaperScreen {
  private static final int CELL = 18;
  private static final int ICON_INSET = 1;
  private static final int MARGIN = 8;
  private static final int MAX_WIDTH = 330;
  private static final int TITLE_Y = 8;
  private static final int SEARCH_Y = 18;
  private static final int FIELD_HEIGHT = 20;
  private static final int GRID_GAP = 4;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int NONE = -1;

  private static final Component SEARCH_HINT = Component.translatable("notebook.icon.search");
  private static final Component NO_ICON = Component.translatable("notebook.icon.none");
  private static final Component NO_MATCH = Component.translatable("notebook.icon.no_match");

  private final Screen back;
  private final Consumer<String> onPick;
  private ItemStack[] stacks = new ItemStack[0];
  private String[] ids = new String[0];
  private @Nullable IconSearch search;
  private int[] matches = new int[0];
  private int matchCount;
  private String query = "";
  private @Nullable EditBox searchBox;

  // Grid, set by init().
  private int gridLeft;
  private int gridTop;
  private int gridBottom;
  private int columns = 1;
  private int scrollRow;

  /**
   * @param back the screen to return to (the card editor)
   * @param onPick receives the chosen item's id, or an empty string for no icon
   */
  ItemPickerScreen(Screen back, Consumer<String> onPick) {
    super(Component.translatable("notebook.icon.title"));
    this.back = back;
    this.onPick = onPick;
  }

  /**
   * Every item but air and those of experiments this world has not turned on (as the creative
   * inventory does), once: stacks to draw, and names and ids to search.
   */
  private void buildList() {
    List<ItemStack> stackList = new ArrayList<>();
    List<String> names = new ArrayList<>();
    List<String> idList = new ArrayList<>();
    ClientLevel level = minecraft.level;
    FeatureFlagSet enabled = level == null ? null : level.enabledFeatures();
    for (Item item : BuiltInRegistries.ITEM) {
      if (item == Items.AIR || (enabled != null && !item.isEnabled(enabled))) {
        continue;
      }
      ItemStack stack = new ItemStack(item);
      stackList.add(stack);
      names.add(stack.getHoverName().getString());
      idList.add(BuiltInRegistries.ITEM.getKey(item).toString());
    }
    stacks = stackList.toArray(ItemStack[]::new);
    ids = idList.toArray(String[]::new);
    search = new IconSearch(names, idList);
    matches = new int[stacks.length];
  }

  @Override
  protected void init() {
    if (search == null) {
      buildList();
    }
    int width = Math.min(this.width - MARGIN * 2, MAX_WIDTH);
    int left = (this.width - width) / 2;
    EditBox box = new PaperField(font, left, SEARCH_Y, width, FIELD_HEIGHT, SEARCH_HINT);
    box.setHint(SEARCH_HINT);
    box.setValue(query);
    box.setResponder(this::filter);
    searchBox = addRenderableWidget(box);
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    ButtonRow row = new ButtonRow(font, left, width, NO_ICON, CommonComponents.GUI_CANCEL);
    addRenderableWidget(
        PaperButton.builder(NO_ICON, button -> pick(""))
            .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
            .build());
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(1), buttonsY, row.width(1), FIELD_HEIGHT)
            .build());
    columns = Math.max(1, width / CELL);
    gridLeft = left + (width - columns * CELL) / 2;
    gridTop = SEARCH_Y + FIELD_HEIGHT + GRID_GAP;
    int rows = Math.max(1, (buttonsY - GRID_GAP - gridTop) / CELL);
    gridBottom = gridTop + rows * CELL;
    filter(query);
    // A resize keeps the row scrolled to, as far as the new grid allows.
    scrollRow = ScrollRange.clamp(scrollRow, rowCount(), visibleRows());
  }

  @Override
  protected void setInitialFocus() {
    EditBox box = searchBox;
    if (box != null) {
      setInitialFocus(box);
    }
  }

  /** Narrows the grid to {@code typed}; back to the top only when the search changed. */
  private void filter(String typed) {
    if (!typed.equals(query)) {
      scrollRow = 0;
    }
    query = typed;
    IconSearch current = search;
    matchCount = current == null ? 0 : current.filter(typed, matches);
  }

  private int rowCount() {
    return (matchCount + columns - 1) / columns;
  }

  private int visibleRows() {
    return (gridBottom - gridTop) / CELL;
  }

  private void pick(String id) {
    onPick.accept(id);
    onClose();
  }

  /** The match under a GUI point, or {@link #NONE}. */
  private int matchAt(double x, double y) {
    if (x < gridLeft || x >= gridLeft + columns * CELL || y < gridTop || y >= gridBottom) {
      return NONE;
    }
    int index = (scrollRow + ((int) y - gridTop) / CELL) * columns + ((int) x - gridLeft) / CELL;
    return index < matchCount ? index : NONE;
  }

  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    if (super.mouseClicked(event, doubleClick)) {
      return true;
    }
    int match =
        event.button() == InputConstants.MOUSE_BUTTON_LEFT ? matchAt(event.x(), event.y()) : NONE;
    if (match == NONE) {
      return false;
    }
    pick(ids[matches[match]]);
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    scrollRow =
        ScrollRange.clamp(scrollRow - (int) Math.signum(scrollY), rowCount(), visibleRows());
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
    int gridRight = gridLeft + columns * CELL;
    graphics.fill(gridLeft, gridTop, gridRight, gridBottom, BookLook.listWash());
    if (matchCount == 0) {
      BookLook.centred(
          graphics,
          font,
          NO_MATCH,
          width / 2,
          (gridTop + gridBottom - font.lineHeight) / 2,
          BookLook.fadedInk());
      return;
    }
    int hovered = matchAt(mouseX, mouseY);
    int first = scrollRow * columns;
    int last = Math.min(matchCount, first + visibleRows() * columns);
    for (int match = first; match < last; match++) {
      int cell = match - first;
      int x = gridLeft + cell % columns * CELL;
      int y = gridTop + cell / columns * CELL;
      if (match == hovered) {
        graphics.fill(x, y, x + CELL, y + CELL, BookLook.selectedWash());
      }
      graphics.item(stacks[matches[match]], x + ICON_INSET, y + ICON_INSET);
    }
    int rows = rowCount();
    int view = visibleRows();
    if (rows > view) {
      int height = gridBottom - gridTop;
      int barHeight = Math.max(CELL / 2, height * view / rows);
      int barY = gridTop + (height - barHeight) * scrollRow / (rows - view);
      graphics.fill(
          gridRight,
          barY,
          gridRight + SCROLL_BAR_THICKNESS,
          barY + barHeight,
          BookLook.scrollBar());
    }
    if (hovered != NONE) {
      graphics.setTooltipForNextFrame(font, stacks[matches[hovered]], mouseX, mouseY);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** Searches as if {@code typed} had been typed in the box; returns how many items match. */
  public int search(String typed) {
    EditBox box = searchBox;
    if (box != null) {
      box.setValue(typed);
    } else {
      filter(typed);
    }
    return matchCount;
  }

  /** The first grid row in view. */
  public int scrolledRow() {
    return scrollRow;
  }

  /** The id of the {@code match}-th item shown, or null past the last one. */
  public @Nullable String shownItem(int match) {
    return match < matchCount ? ids[matches[match]] : null;
  }

  /** GUI position of the middle of the {@code match}-th item shown (scrolled to the top). */
  public int[] itemCentre(int match) {
    return new int[] {
      gridLeft + match % columns * CELL + CELL / 2, gridTop + match / columns * CELL + CELL / 2
    };
  }
}
