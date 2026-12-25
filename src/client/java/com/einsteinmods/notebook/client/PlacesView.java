package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.PlacesLayout;
import com.einsteinmods.notebook.core.ScrollRange;
import com.einsteinmods.notebook.core.TileGrid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Coordinates section: the notebook's places, in the order they were added, as a list or a grid
 * (the player's choice, the same in every world: {@link SettingsStore}), and only those of the
 * dimension the player is in unless they ask for all. A row shows the place's icon and name, its
 * coordinates and dimension, its Nether or Overworld equivalent, and, when the player is in the
 * same dimension, how far and in which direction it is. A tile shows the icon, the name and the
 * distance (or, in another dimension, the dimension's name); hovering it shows the rest in a
 * tooltip. Clicking a row or tile edits the place (or only shows it, read-only); "+ New place" adds
 * one.
 *
 * <p>Instead of the player's own places it shows a shared list when one is chosen in the sidebar
 * ({@link PlacesSource}): the same rows, plus its people (owner) or Leave (guest), its name, and a
 * copy of one of the player's own.
 *
 * <p>Cost: the fixed texts are laid out when the notebook changes ({@link #refresh}). A frame draws
 * only the rows or tiles in view; each keeps its distance text with the {@link PlayerSpot#stamp} it
 * was made for and remakes it (and refits the name beside it) only when the player moved to another
 * block or dimension. The tooltip is made only when another tile is hovered, the notebook changes
 * or the player moves. A frame of a still player allocates nothing of this view's own (vanilla's
 * tooltip drawing does, while a tile is hovered).
 */
final class PlacesView implements SectionView {
  private static final int MARGIN = 6;
  private static final int ROW_HEIGHT = 36;
  private static final int ROW_GAP = 4;
  private static final int ROW_STRIDE = ROW_HEIGHT + ROW_GAP;
  private static final int PADDING = 3;
  private static final int ICON_SIZE = 16;
  private static final int ICON_GAP = 4;
  private static final int STRIP_WIDTH = 2;
  private static final int TEXT_GAP = 6;
  private static final int LINE_HEIGHT = 11;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int SCROLL_STEP = 16;
  private static final int NONE = -1;

  /** The pin sits this far from the corner of a row or tile. */
  private static final int PIN_INSET = 2;

  private static final int NO_STRIP = 0;

  // Grid tiles: icon on top (a faded compass when there is none), then the name and the distance,
  // which wraps to a
  // second line when it does not fit ("120 blocks ·" / "South"); all centred.
  private static final int TILE_MIN_WIDTH = 80;
  private static final int TILE_GAP = 4;
  private static final int TILE_ICON_TOP = STRIP_WIDTH + PADDING;
  private static final int TILE_NAME_TOP = TILE_ICON_TOP + ICON_SIZE + PADDING;
  private static final int GLYPH_HEIGHT = 8;
  private static final int TILE_TEXT_HEIGHT = LINE_HEIGHT * 2 + GLYPH_HEIGHT;
  private static final int TILE_HEIGHT = TILE_NAME_TOP + TILE_TEXT_HEIGHT + PADDING;
  // The compass item's texture, drawn half transparent on a tile without an icon: no box behind
  // it, like the real icons. A sprite (GuiGraphicsExtractor#blitSprite with a colour), not an item:
  // items have no transparency, and a fill over one would show as a grey box. A missing texture
  // draws vanilla's missing sprite (TextureAtlas#getSprite), never a crash.
  private static final Identifier NO_ICON = Identifier.withDefaultNamespace("item/compass_16");

  private static final Component LAYOUT = Component.translatable("notebook.place.layout");
  // "View: List" / "View: Grid", labelled like vanilla's CycleButton (CommonComponents
  // #optionNameValue). A plain Button, not a CycleButton: CycleButton#mouseScrolled switches the
  // value on every wheel notch over it, which would flip the view and rewrite the settings file.
  private static final Component LAYOUT_LIST =
      CommonComponents.optionNameValue(
          LAYOUT, Component.translatable("notebook.place.layout.list"));
  private static final Component LAYOUT_GRID =
      CommonComponents.optionNameValue(
          LAYOUT, Component.translatable("notebook.place.layout.grid"));

  private static final Component FILTER = Component.translatable("notebook.place.dimension");
  private static final Component FILTER_HERE =
      CommonComponents.optionNameValue(
          FILTER, Component.translatable("notebook.place.filter.here"));
  private static final Component FILTER_ALL =
      CommonComponents.optionNameValue(FILTER, Component.translatable("notebook.place.filter.all"));

  private final NotebookScreen screen;
  private final NotebookStore store;
  private final LiveClient live;
  private final SettingsStore settings;
  private final Font font;

  // The places shown, rebuilt by refresh(): all, or those of the dimension the player was in.
  private Place[] places = new Place[0];
  private ItemStack[] icons = new ItemStack[0];
  private int[] strips = new int[0];
  private FormattedCharSequence[] positions = new FormattedCharSequence[0];
  private FormattedCharSequence[] equivalents = new FormattedCharSequence[0];

  // Name and distance of each row or tile, remade when the player moves (see the class notes).
  private FormattedCharSequence[] names = new FormattedCharSequence[0];
  private int[] nameWidths = new int[0];
  private FormattedCharSequence[] distances = new FormattedCharSequence[0];
  private int[] distanceWidths = new int[0];
  private FormattedCharSequence[] wrapped = new FormattedCharSequence[0];
  private int[] wrappedWidths = new int[0];
  private int[] madeFor = new int[0];

  /** Which are pinned to the game screen. */
  private boolean[] pinned = new boolean[0];

  private int scroll;

  /** The dimension {@link #places} were chosen for, empty when they are all shown. */
  private String shownDimension = "";

  /** How many places are left out, and the line that says so. */
  private int elsewhere;

  private FormattedCharSequence elsewhereLine = FormattedCharSequence.EMPTY;

  // The hovered tile's tooltip, remade when another tile is hovered or the texts change.
  private List<FormattedCharSequence> tooltip = List.of();
  private int tooltipIndex = NONE;
  private int tooltipStamp = NONE;

  // Area and layout, set by init().
  private int areaLeft;
  private int areaRight;
  private int areaBottom;
  private int screenBottom;
  private int barBottom = NotebookScreen.TOP_BAR_HEIGHT;
  private PlacesLayout layout = PlacesLayout.LIST;
  private TileGrid grid = TileGrid.fit(TILE_MIN_WIDTH, TILE_MIN_WIDTH, TILE_HEIGHT, TILE_GAP);
  private @Nullable Button addButton;
  private @Nullable Button copyButton;
  private @Nullable Button shareButton;

  /** Where the places shown come from, set by {@link #refresh}. */
  private PlacesSource source;

  private @Nullable Button layoutButton;
  private @Nullable Button filterButton;

  PlacesView(
      NotebookScreen screen,
      NotebookStore store,
      LiveClient live,
      SettingsStore settings,
      Font font) {
    this.screen = screen;
    this.store = store;
    this.live = live;
    this.source = new PlacesSource.Own(store);
    this.settings = settings;
    this.font = font;
  }

  @Override
  public void init(int left, int right, int bottom) {
    areaLeft = left;
    areaRight = right;
    screenBottom = bottom;
    // Only a look, both of them: they work in a read-only notebook too.
    layout = settings.placesLayout();
    grid = TileGrid.fit(areaRight - areaLeft, TILE_MIN_WIDTH, TILE_HEIGHT, TILE_GAP);
    Toolbar toolbar = new Toolbar(font);
    filterButton =
        toolbar.add(
            screen.addButton(
                PaperButton.builder(
                        settings.placesHereOnly() ? FILTER_HERE : FILTER_ALL,
                        button -> switchFilter())
                    .tooltip(Tooltip.create(Component.translatable("notebook.place.filter.hint")))
                    .size(0, Toolbar.BUTTON_HEIGHT)
                    .build()),
            FILTER_HERE,
            FILTER_ALL);
    layoutButton =
        toolbar.add(
            screen.addButton(
                PaperButton.builder(
                        layoutLabel(layout),
                        button ->
                            switchLayout(
                                layout == PlacesLayout.GRID
                                    ? PlacesLayout.LIST
                                    : PlacesLayout.GRID))
                    .size(0, Toolbar.BUTTON_HEIGHT)
                    .build()),
            LAYOUT_LIST,
            LAYOUT_GRID);
    copyButton = null;
    shareButton = null;
    LiveUpdate.Entry entry = live.selectedEntry(LiveKind.PLACES);
    LiveRole role = entry == null ? LiveRole.OWNER : entry.role();
    if (entry != null) {
      shareButton = LiveActions.add(toolbar, screen, live, entry);
      if (role.canEdit()) {
        copyButton = LiveActions.button(toolbar, screen, "notebook.place.copy", this::copyOwn);
      }
    }
    addButton =
        role.canEdit()
            ? LiveActions.button(toolbar, screen, "notebook.place.add", this::addPlace)
            : null;
    barBottom = toolbar.layOut(left, right, 0);
  }

  /** Forgets the scroll offset (other places are shown). */
  void resetScroll() {
    scroll = 0;
  }

  @Override
  public int top() {
    return barBottom;
  }

  /** Shows the places of every dimension, or only of the one the player is in; remembers it. */
  private void switchFilter() {
    settings.setPlacesHereOnly(!settings.placesHereOnly());
    Objects.requireNonNull(filterButton)
        .setMessage(settings.placesHereOnly() ? FILTER_HERE : FILTER_ALL);
    scroll = 0;
    screen.layOut();
  }

  private static Component layoutLabel(PlacesLayout value) {
    return value == PlacesLayout.GRID ? LAYOUT_GRID : LAYOUT_LIST;
  }

  /** Shows the places as a list or a grid, keeping the first one in view; remembers the choice. */
  private void switchLayout(PlacesLayout next) {
    if (next == layout) {
      return;
    }
    int first = layout == PlacesLayout.GRID ? grid.firstVisible(scroll) : scroll / ROW_STRIDE;
    layout = next;
    Objects.requireNonNull(layoutButton).setMessage(layoutLabel(next));
    settings.setPlacesLayout(next);
    scroll = layout == PlacesLayout.GRID ? grid.tileTop(first) : first * ROW_STRIDE;
    scroll = ScrollRange.clamp(scroll, contentHeight(), viewHeight());
    Arrays.fill(madeFor, NONE);
    tooltipIndex = NONE;
  }

  // ---------------------------------------------------------------------------------------------
  // Layout, rebuilt on every change (never per frame).

  @Override
  public void refresh() {
    LiveUpdate.Entry entry = live.selectedEntry(LiveKind.PLACES);
    source = entry == null ? new PlacesSource.Own(store) : new PlacesSource.Shared(live, entry);
    boolean canAdd = source.canAdd();
    Button add = addButton;
    if (add != null) {
      add.active = canAdd;
    }
    Button copy = copyButton;
    if (copy != null) {
      copy.active = canAdd && !store.notebook().places().isEmpty();
    }
    PlayerSpot spot = screen.spot();
    spot.update();
    shownDimension = dimensionToShow();
    List<Place> all = source.places();
    List<Place> list = all;
    if (!shownDimension.isEmpty()) {
      list = list.stream().filter(spot::sameDimension).toList();
    }
    elsewhere = all.size() - list.size();
    boolean footer = elsewhere > 0 && !list.isEmpty();
    elsewhereLine =
        footer
            ? fitted(
                Component.translatable(
                    NotebookScreen.plural("notebook.place.elsewhere", elsewhere), elsewhere),
                areaRight - areaLeft)
            : FormattedCharSequence.EMPTY;
    areaBottom = screenBottom - MARGIN - (footer ? LINE_HEIGHT : 0);
    int count = list.size();
    places = list.toArray(new Place[0]);
    icons = new ItemStack[count];
    strips = new int[count];
    positions = new FormattedCharSequence[count];
    equivalents = new FormattedCharSequence[count];
    names = new FormattedCharSequence[count];
    nameWidths = new int[count];
    distances = new FormattedCharSequence[count];
    distanceWidths = new int[count];
    wrapped = new FormattedCharSequence[count];
    wrappedWidths = new int[count];
    madeFor = new int[count];
    pinned = new boolean[count];
    int width = textRight() - textLeft();
    for (int index = 0; index < count; index++) {
      Place place = places[index];
      icons[index] = Looks.icon(place.icon());
      Dye color = place.color();
      strips[index] = color == null ? NO_STRIP : Looks.color(color);
      positions[index] = fitted(Looks.position(place), width);
      pinned[index] = live.pins().pinned(source.ref(place));
      Component equivalent = Looks.equivalent(place);
      equivalents[index] =
          equivalent == null
              ? FormattedCharSequence.EMPTY
              : fitted(equivalent, width - PinIcon.SIZE - PIN_INSET);
      madeFor[index] = NONE;
    }
    tooltipIndex = NONE;
    scroll = ScrollRange.clamp(scroll, contentHeight(), viewHeight());
  }

  @Override
  public @Nullable Component hint() {
    if (places.length == 0 && elsewhere > 0) {
      return Component.translatable(
          NotebookScreen.plural("notebook.place.none_here", elsewhere), elsewhere);
    }
    if (places.length > 0) {
      return null;
    }
    if (source instanceof PlacesSource.Shared shared) {
      return LiveClient.text(
          LiveKind.PLACES,
          shared.content() == null ? "notebook.live.loading" : "notebook.place.none");
    }
    return source.editable() ? Component.translatable("notebook.place.none") : null;
  }

  /** The only dimension to show, or empty for all (also when the player's is not known). */
  private String dimensionToShow() {
    return settings.placesHereOnly() ? screen.spot().dimensionNow() : "";
  }

  private FormattedCharSequence fitted(Component text, int width) {
    return screen.fit(text.getString(), width);
  }

  private int textLeft() {
    return areaLeft + STRIP_WIDTH + PADDING + ICON_SIZE + ICON_GAP;
  }

  private int textRight() {
    return areaRight - PADDING - SCROLL_BAR_THICKNESS;
  }

  private int contentHeight() {
    return layout == PlacesLayout.GRID
        ? grid.contentHeight(places.length)
        : places.length * ROW_STRIDE;
  }

  /**
   * A tile's second distance line: the rest of {@code line} after its first wrapped line, cut with
   * an ellipsis when it would need a third.
   */
  private FormattedCharSequence secondLine(
      Component line, List<FormattedCharSequence> lines, int width) {
    if (lines.size() < 2) {
      return FormattedCharSequence.EMPTY;
    }
    if (lines.size() == 2) {
      return lines.get(1);
    }
    String whole = line.getString();
    String first = NotebookScreen.plain(lines.getFirst());
    String rest = whole.startsWith(first) ? whole.substring(first.length()) : whole;
    return NotebookScreen.fit(font, rest.strip(), width, line.getStyle());
  }

  private int viewHeight() {
    return areaBottom - barBottom;
  }

  /**
   * Remakes row or tile {@code index}'s distance and the name fitted beside or above it, if the
   * player moved since they were made. Allocates only then.
   */
  private void refreshDistance(int index) {
    PlayerSpot spot = screen.spot();
    if (madeFor[index] == spot.stamp()) {
      return;
    }
    madeFor[index] = spot.stamp();
    Component distance = spot.distanceTo(places[index]);
    if (layout == PlacesLayout.GRID) {
      // A tile always has a second line: in another dimension, that dimension's name.
      int width = grid.tileWidth() - PADDING * 2;
      Component line = distance == null ? Looks.dimension(places[index].dimension()) : distance;
      List<FormattedCharSequence> lines = font.split(line, width);
      distances[index] = lines.isEmpty() ? FormattedCharSequence.EMPTY : lines.getFirst();
      distanceWidths[index] = font.width(distances[index]);
      wrapped[index] = secondLine(line, lines, width);
      wrappedWidths[index] = font.width(wrapped[index]);
      names[index] = screen.fit(places[index].name(), width);
      nameWidths[index] = font.width(names[index]);
      return;
    }
    int width = textRight() - textLeft();
    if (distance == null) {
      distances[index] = FormattedCharSequence.EMPTY;
      distanceWidths[index] = 0;
    } else {
      distances[index] = fitted(distance, width / 2);
      distanceWidths[index] = font.width(distances[index]);
    }
    int nameWidth = distanceWidths[index] == 0 ? width : width - distanceWidths[index] - TEXT_GAP;
    names[index] = screen.fit(places[index].name(), nameWidth);
  }

  // ---------------------------------------------------------------------------------------------
  // Changes.

  private void addPlace() {
    PlacesSource now = source;
    if (now.canAdd()) {
      screen.openChild(new PlaceEditScreen(screen, null, now::add, null, true, isShared(now)));
    }
  }

  /** Opens a place's editor. */
  private void editPlace(int index) {
    PlacesSource now = source;
    Place place = places[index];
    screen.openChild(
        new PlaceEditScreen(
            screen,
            place,
            // Named by its id: a change made meanwhile never makes it overwrite another place.
            edited -> now.replace(edited.withId(place.id())),
            () -> now.remove(place.id()),
            now.editable(),
            isShared(now)));
  }

  private static boolean isShared(PlacesSource source) {
    return source instanceof PlacesSource.Shared;
  }

  /** Copies one of the player's own places to the shared list: theirs stays as it is. */
  private void copyOwn() {
    PlacesSource now = source;
    List<Place> own = store.notebook().places();
    if (!now.canAdd()) {
      return;
    }
    screen.openChild(
        PlacePickerScreen.toCopy(
            screen,
            own,
            id -> {
              for (Place place : own) {
                if (place.id().equals(id)) {
                  now.add(place.withId(Place.newId()));
                  return;
                }
              }
            }));
  }

  // ---------------------------------------------------------------------------------------------
  // Input.

  /** The row or tile at a GUI point, or {@link #NONE}. */
  private int rowAt(double x, double y) {
    if (x < areaLeft || x >= areaRight || y < barBottom || y >= areaBottom) {
      return NONE;
    }
    int content = (int) y - barBottom + scroll;
    if (layout == PlacesLayout.GRID) {
      return grid.indexAt((int) x - areaLeft, content, places.length);
    }
    int row = content / ROW_STRIDE;
    return row < places.length && content % ROW_STRIDE < ROW_HEIGHT ? row : NONE;
  }

  /** A row's pin is at its bottom right corner, under the distance; a tile's at its top right. */
  private int pinLeft(int index) {
    return layout == PlacesLayout.GRID
        ? areaLeft + grid.tileLeft(index) + grid.tileWidth() - PIN_INSET - PinIcon.SIZE
        : textRight() - PinIcon.SIZE;
  }

  private int pinTop(int index) {
    return layout == PlacesLayout.GRID
        ? barBottom + grid.tileTop(index) - scroll + STRIP_WIDTH + PIN_INSET
        : barBottom + index * ROW_STRIDE - scroll + ROW_HEIGHT - PIN_INSET - PinIcon.SIZE;
  }

  @Override
  public boolean mouseClicked(double x, double y) {
    int row = rowAt(x, y);
    if (row == NONE) {
      return false;
    }
    if (store.editable() && PinIcon.at(pinLeft(row), pinTop(row), x, y)) {
      live.pins().toggle(source.ref(places[row]));
      screen.layOut();
      return true;
    }
    editPlace(row);
    return true;
  }

  @Override
  public boolean mouseDragged(double x, double y) {
    return false;
  }

  @Override
  public boolean mouseReleased(double x, double y) {
    return false;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double sideways, double upDown) {
    scroll =
        ScrollRange.clamp(
            scroll - (int) Math.round(upDown * SCROLL_STEP), contentHeight(), viewHeight());
    return true;
  }

  @Override
  public boolean dragging() {
    return false;
  }

  @Override
  public void cancelPress() {}

  // ---------------------------------------------------------------------------------------------
  // Drawing: precomputed arrays only; distance texts remade only after the player moved.

  @Override
  public void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    if (!shownDimension.equals(dimensionToShow())) {
      screen.layOut(); // The player went through a portal with the notebook open.
    }
    graphics.enableScissor(areaLeft, barBottom, areaRight + BookLook.PAPER_SHADOW, areaBottom);
    int hovered = rowAt(mouseX, mouseY);
    if (layout == PlacesLayout.GRID) {
      extractTiles(graphics, hovered);
    } else {
      extractRows(graphics, hovered);
    }
    boolean canPin = hovered != NONE && store.editable();
    if (canPin) {
      PinIcon.extractHovered(
          graphics, font, pinLeft(hovered), pinTop(hovered), pinned[hovered], mouseX, mouseY);
    }
    graphics.disableScissor();
    int content = contentHeight();
    int view = viewHeight();
    if (content > view) {
      int barHeight = Math.max(MARGIN, view * view / content);
      int barY = barBottom + (view - barHeight) * scroll / (content - view);
      graphics.fill(
          areaRight - SCROLL_BAR_THICKNESS,
          barY,
          areaRight,
          barY + barHeight,
          BookLook.scrollBar());
    }
    graphics.text(font, elsewhereLine, areaLeft, areaBottom + 2, BookLook.fadedInk(), false);
    if (layout == PlacesLayout.GRID
        && hovered != NONE
        && !(canPin && PinIcon.at(pinLeft(hovered), pinTop(hovered), mouseX, mouseY))) {
      // The lines are cached (tooltipFor), but vanilla's tooltip code allocates its own objects
      // every frame the tooltip shows, as for any vanilla tooltip; only while a tile is hovered.
      graphics.setTooltipForNextFrame(font, tooltipFor(hovered), mouseX, mouseY);
    }
  }

  private void extractRows(GuiGraphicsExtractor graphics, int hovered) {
    int first = scroll / ROW_STRIDE;
    int textLeft = textLeft();
    int textRight = textRight();
    for (int row = first; row < places.length; row++) {
      int top = barBottom + row * ROW_STRIDE - scroll;
      if (top >= areaBottom) {
        break;
      }
      refreshDistance(row);
      BookLook.slip(graphics, areaLeft, top, areaRight, top + ROW_HEIGHT, row, row == hovered);
      if (strips[row] != NO_STRIP) {
        graphics.fill(
            areaLeft + 1, top + 1, areaLeft + 1 + STRIP_WIDTH, top + ROW_HEIGHT - 1, strips[row]);
      }
      if (!icons[row].isEmpty()) {
        graphics.item(icons[row], areaLeft + STRIP_WIDTH + PADDING, top + PADDING);
      }
      int lineY = top + PADDING + 1;
      graphics.text(font, names[row], textLeft, lineY, BookLook.ink(), false);
      if (distanceWidths[row] > 0) {
        graphics.text(
            font,
            distances[row],
            textRight - distanceWidths[row],
            lineY,
            BookLook.greenInk(),
            false);
      }
      lineY += LINE_HEIGHT;
      graphics.text(font, positions[row], textLeft, lineY, BookLook.fadedInk(), false);
      lineY += LINE_HEIGHT;
      graphics.text(font, equivalents[row], textLeft, lineY, BookLook.purpleInk(), false);
      if (pinned[row] && row != hovered) {
        PinIcon.extract(graphics, pinLeft(row), pinTop(row));
      }
    }
  }

  private void extractTiles(GuiGraphicsExtractor graphics, int hovered) {
    int end = grid.endVisible(scroll, viewHeight(), places.length);
    int width = grid.tileWidth();
    // Two map lookups per frame; looked up each frame so a resource reload never leaves it stale.
    TextureAtlasSprite noIcon =
        Minecraft.getInstance()
            .getAtlasManager()
            .getAtlasOrThrow(AtlasIds.ITEMS)
            .getSprite(NO_ICON);
    for (int tile = grid.firstVisible(scroll); tile < end; tile++) {
      if (tile % grid.columns() == 0) {
        // Vanilla compares each element with all those of its stratum: one per row keeps that
        // short.
        graphics.nextStratum();
      }
      refreshDistance(tile);
      int left = areaLeft + grid.tileLeft(tile);
      int top = barBottom + grid.tileTop(tile) - scroll;
      int centre = left + width / 2;
      BookLook.slip(graphics, left, top, left + width, top + TILE_HEIGHT, tile, tile == hovered);
      if (strips[tile] != NO_STRIP) {
        graphics.fill(left + 1, top + 1, left + width - 1, top + 1 + STRIP_WIDTH, strips[tile]);
      }
      int iconLeft = centre - ICON_SIZE / 2;
      int iconTop = top + TILE_ICON_TOP;
      if (icons[tile].isEmpty()) {
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            noIcon,
            iconLeft,
            iconTop,
            ICON_SIZE,
            ICON_SIZE,
            BookLook.noIconTint());
      } else {
        graphics.item(icons[tile], iconLeft, iconTop);
      }
      int nameY = top + TILE_NAME_TOP;
      graphics.text(font, names[tile], centre - nameWidths[tile] / 2, nameY, BookLook.ink(), false);
      graphics.text(
          font,
          distances[tile],
          centre - distanceWidths[tile] / 2,
          nameY + LINE_HEIGHT,
          BookLook.greenInk(),
          false);
      graphics.text(
          font,
          wrapped[tile],
          centre - wrappedWidths[tile] / 2,
          nameY + LINE_HEIGHT * 2,
          BookLook.greenInk(),
          false);
      if (pinned[tile] && tile != hovered) {
        PinIcon.extract(graphics, pinLeft(tile), pinTop(tile));
      }
    }
  }

  /**
   * Tile {@code index}'s tooltip: the whole name, coordinates and dimension, the Nether or
   * Overworld equivalent and the distance. Made only when another tile is hovered, the notebook
   * changed or the player moved.
   */
  private List<FormattedCharSequence> tooltipFor(int index) {
    int stamp = screen.spot().stamp();
    if (tooltipIndex == index && tooltipStamp == stamp) {
      return tooltip;
    }
    tooltipIndex = index;
    tooltipStamp = stamp;
    Place place = places[index];
    List<FormattedCharSequence> lines = new ArrayList<>();
    lines.add(Component.literal(place.name()).getVisualOrderText());
    lines.add(Looks.position(place).getVisualOrderText());
    Component equivalent = Looks.equivalent(place);
    if (equivalent != null) {
      lines.add(equivalent.getVisualOrderText());
    }
    Component distance = screen.spot().distanceTo(place);
    if (distance != null) {
      lines.add(distance.getVisualOrderText());
    }
    tooltip = List.copyOf(lines);
    return tooltip;
  }

  @Override
  public void extractDragged(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {}

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** The layout shown now. */
  PlacesLayout layout() {
    return layout;
  }

  /** GUI position of the list/grid button. */
  int[] layoutButton() {
    return centre(layoutButton);
  }

  /** GUI position of the shared list's Share button. */
  int[] shareButton() {
    return centre(shareButton);
  }

  /** GUI position of the button that copies one of the player's own places. */
  int[] copyButton() {
    return centre(copyButton);
  }

  /** GUI position of "+ New place". */
  int[] addButton() {
    return centre(addButton);
  }

  /** GUI position of the dimension filter's button. */
  int[] filterButton() {
    return centre(filterButton);
  }

  /** The names of the places shown, in order. */
  List<String> shownNames() {
    return Arrays.stream(places).map(Place::name).toList();
  }

  private static int[] centre(@Nullable Button shown) {
    Button button = Objects.requireNonNull(shown);
    return new int[] {
      button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2
    };
  }

  /** GUI position of the middle of place {@code index}'s tile (the grid scrolled to the top). */
  int[] tileCentre(int index) {
    return new int[] {
      areaLeft + grid.tileLeft(index) + grid.tileWidth() / 2,
      barBottom + grid.tileTop(index) - scroll + TILE_HEIGHT / 2
    };
  }

  /**
   * The texts tile {@code index} shows: name, then distance or dimension (its two lines joined by a
   * space when it wraps), as last drawn.
   */
  List<String> tileTexts(int index) {
    refreshDistance(index);
    String second = NotebookScreen.plain(wrapped[index]);
    String first = NotebookScreen.plain(distances[index]);
    return List.of(
        NotebookScreen.plain(names[index]),
        second.isEmpty() ? first : first.stripTrailing() + " " + second.strip());
  }

  /** The lines of the tooltip last made for a hovered tile, or none since the last change. */
  List<String> tooltipTexts() {
    return tooltipIndex == NONE ? List.of() : tooltip.stream().map(NotebookScreen::plain).toList();
  }

  /** GUI position of the middle of place {@code index}'s row (the list scrolled to the top). */
  int[] rowCentre(int index) {
    return new int[] {
      (areaLeft + areaRight) / 2, barBottom + index * ROW_STRIDE - scroll + ROW_HEIGHT / 2
    };
  }

  /** The texts row {@code index} shows: name, distance, position, equivalent (as last drawn). */
  List<String> rowTexts(int index) {
    refreshDistance(index);
    return List.of(
        NotebookScreen.plain(names[index]),
        NotebookScreen.plain(distances[index]),
        NotebookScreen.plain(positions[index]),
        NotebookScreen.plain(equivalents[index]));
  }

  /** GUI position of row or tile {@code index}'s pin. */
  int[] pin(int index) {
    return new int[] {pinLeft(index) + PinIcon.SIZE / 2, pinTop(index) + PinIcon.SIZE / 2};
  }
}
