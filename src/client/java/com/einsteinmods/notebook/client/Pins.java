package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.Followed;
import com.einsteinmods.notebook.core.ItemRef;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.Pin;
import com.einsteinmods.notebook.core.PinPaper;
import com.einsteinmods.notebook.core.Pinned;
import com.einsteinmods.notebook.core.Place;
import com.einsteinmods.notebook.core.StickyNote;
import com.einsteinmods.notebook.core.Subtask;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The cards, sticky notes and places pinned to the game screen ({@link Pin}), drawn as in the
 * notebook, a long card with only some of its subtasks. With the inventory (or any container), the
 * chat or the pause menu open they are drawn over it instead, each with a cross that unpins it and
 * a button that lets the world show through its paper ({@link PinPaper}), and can be dragged. A key
 * (none until the player chooses it) or the notebook's settings hide them all.
 *
 * <p>Cost: per client tick, one click counter. Per frame with nothing pinned or all hidden, a few
 * fields read. With pins, only their own drawing: they are laid out again only when the notebook is
 * another one ({@link Notebook} never changes), something shared changes ({@link LivePins}) or a
 * screen opens, and a place's distance when the player changes block. Client thread only.
 */
final class Pins implements HudElement {
  static final Component SHOWN = Component.translatable("notebook.pin.shown");
  static final Component HIDDEN = Component.translatable("notebook.pin.hidden");

  private static final Component MAKE_CLEAR = Component.translatable("notebook.pin.clear.make");
  private static final Component MAKE_SOLID = Component.translatable("notebook.pin.solid.make");

  /** Its name in Controls and in {@code options.txt}. */
  private static final String KEY = "key.handynotebook.toggle_pins";

  private static final Identifier ID =
      Identifier.fromNamespaceAndPath(NotebookClient.MOD_ID, "pins");
  private static final Component CLOSE_GLYPH = Component.literal("✕");
  private static final int CARD_WIDTH = BoardView.CARD_WIDTH;
  private static final int MAX_SUBTASKS = 8;
  private static final int MAX_NOTE_LINES = 10;

  /** Kept free between a pin and the edges of the screen. */
  private static final int MARGIN = 4;

  private static final int PLACE_HEIGHT = 38;
  private static final int PLACE_STRIP = 2;
  private static final int PLACE_PADDING = 4;
  private static final int PLACE_ICON = 16;
  private static final int LINE_HEIGHT = 11;

  private static final int BUTTON_SIZE = 11;
  private static final int NONE = -1;
  private static final View[] NO_VIEWS = {};

  /** Something pinned, ready to draw; what depends on its kind is in the subclasses. */
  private abstract static class View {
    private final Pinned pinned;
    private final int width;
    private final int height;

    private View(Pinned pinned, int width, int height) {
      this.pinned = pinned;
      this.width = width;
      this.height = height;
    }

    abstract void extract(GuiGraphicsExtractor graphics, int left, int top, boolean clear);
  }

  private final NotebookStore store;
  private final SettingsStore settings;
  private final LivePins live;
  private final KeyMapping key;
  private final PlayerSpot spot = new PlayerSpot();

  /** Whether the key has been down since the last press: holding it repeats the click. */
  private boolean held;

  /** What {@link #views} were made from, or null to make them again. */
  private @Nullable Notebook laidOut;

  /** The {@link LivePins#stamp} they were made at. */
  private int liveStamp;

  private View[] views = NO_VIEWS;

  private int dragged = NONE;
  private int grabX;
  private int grabY;

  Pins(NotebookStore store, SettingsStore settings, LivePins live) {
    this.store = store;
    this.settings = settings;
    this.live = live;
    this.key =
        KeyMappingHelper.registerKeyMapping(
            new KeyMapping(KEY, InputConstants.UNKNOWN.getValue(), QuickPlaces.CATEGORY));
  }

  void register() {
    // Under the chat and the list of players, over the rest.
    HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ID, this);
    ScreenEvents.AFTER_INIT.register(
        (minecraft, screen, width, height) -> screenOpened(minecraft, screen));
  }

  /** {@code ClientTickEvents.END_CLIENT_TICK}. */
  void tick(Minecraft minecraft) {
    boolean clicked = false;
    while (key.consumeClick()) {
      clicked = true;
    }
    LocalPlayer player = minecraft.player;
    if (clicked && !held && player != null) {
      settings.setPinsShown(!settings.pinsShown());
      player.sendOverlayMessage(settings.pinsShown() ? SHOWN : HIDDEN);
    }
    held = key.isDown();
  }

  /** The screens where pins can be moved and closed: those with the mouse free over the world. */
  private static boolean arranges(@Nullable Screen screen) {
    return screen instanceof AbstractContainerScreen<?>
        || screen instanceof ChatScreen
        || screen instanceof PauseScreen;
  }

  private void screenOpened(Minecraft minecraft, Screen screen) {
    laidOut = null; // The font or its size may have changed.
    dragged = NONE;
    if (!arranges(screen)) {
      return;
    }
    // Over a container's slots, but under the item on the mouse and the tooltips.
    ScreenEvents.afterForeground(screen)
        .register(
            (shown, graphics, mouseX, mouseY, partialTick) -> {
              if (visible(minecraft)) {
                extract(graphics, minecraft.font, mouseX, mouseY, true);
              }
            });
    ScreenMouseEvents.allowMouseClick(screen)
        .register((shown, event) -> !visible(minecraft) || !clicked(minecraft, shown, event));
    ScreenMouseEvents.allowMouseDrag(screen)
        .register((shown, event, sideways, upDown) -> dragged == NONE);
    ScreenMouseEvents.allowMouseRelease(screen)
        .register((shown, event) -> !released(minecraft, shown, event));
  }

  /** Whether there is anything to draw, laying it out first if the notebook changed. */
  private boolean visible(Minecraft minecraft) {
    if (!settings.pinsShown() || minecraft.gui.hud.isHidden()) {
      return false;
    }
    Notebook notebook = store.notebook();
    if (notebook != laidOut || live.stamp() != liveStamp) {
      layOut(minecraft.font, notebook);
    }
    return views.length > 0;
  }

  /** The HUD's part; the screens that arrange the pins draw them themselves. */
  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
    Minecraft minecraft = Minecraft.getInstance();
    if (visible(minecraft) && !arranges(minecraft.gui.screen())) {
      extract(graphics, minecraft.font, NONE, NONE, false);
    }
  }

  private void extract(
      GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, boolean arranging) {
    spot.update();
    int width = graphics.guiWidth();
    int height = graphics.guiHeight();
    int hovered = arranging && dragged == NONE ? viewAt(mouseX, mouseY, width, height) : dragged;
    for (int index = 0; index < views.length; index++) {
      View view = views[index];
      int left = left(index, width);
      int top = top(index, height);
      if (index == dragged) {
        left =
            MARGIN + Math.clamp(mouseX - grabX - MARGIN, 0, Math.max(0, room(width, view.width)));
        top =
            MARGIN + Math.clamp(mouseY - grabY - MARGIN, 0, Math.max(0, room(height, view.height)));
      }
      graphics.nextStratum(); // One over another covers its text too.
      view.extract(graphics, left, top, view.pinned.pin().paper().clear(settings.pinsClear()));
      if (arranging && store.editable()) {
        extractButtons(graphics, font, view, left, top, mouseX, mouseY, index == hovered);
      }
    }
  }

  /** The two buttons at a pin's top right corner: see-through or not, and close. */
  private void extractButtons(
      GuiGraphicsExtractor graphics,
      Font font,
      View view,
      int left,
      int top,
      int mouseX,
      int mouseY,
      boolean hovered) {
    if (hovered) {
      graphics.outline(left, top, view.width, view.height, BookLook.chosenInk());
    }
    int x = closeLeft(view, left);
    boolean over = hovered && inside(mouseX, mouseY, x, top, BUTTON_SIZE, BUTTON_SIZE);
    extractButton(graphics, x, top);
    graphics.text(
        font,
        CLOSE_GLYPH,
        x + (BUTTON_SIZE - font.width(CLOSE_GLYPH) + 1) / 2,
        top + 2,
        over ? BookLook.redInk() : BookLook.ink(),
        false);

    x = clearLeft(view, left);
    over = hovered && inside(mouseX, mouseY, x, top, BUTTON_SIZE, BUTTON_SIZE);
    extractButton(graphics, x, top);
    int ink = over ? BookLook.blueInk() : BookLook.ink();
    int half = x + BUTTON_SIZE / 2;
    // A box half full, half empty.
    graphics.outline(x + 2, top + 2, BUTTON_SIZE - 4, BUTTON_SIZE - 4, ink);
    graphics.fill(x + 3, top + 3, half, top + BUTTON_SIZE - 3, ink);
    if (over) {
      boolean clear = view.pinned.pin().paper().clear(settings.pinsClear());
      graphics.setTooltipForNextFrame(font, clear ? MAKE_SOLID : MAKE_CLEAR, mouseX, mouseY);
    }
  }

  private static void extractButton(GuiGraphicsExtractor graphics, int x, int top) {
    graphics.fill(x, top, x + BUTTON_SIZE, top + BUTTON_SIZE, BookLook.slipBorder());
    graphics.fill(x + 1, top + 1, x + BUTTON_SIZE - 1, top + BUTTON_SIZE - 1, BookLook.slip());
  }

  private static int closeLeft(View view, int left) {
    return left + view.width - BUTTON_SIZE;
  }

  /** Beside the cross, sharing the line between them. */
  private static int clearLeft(View view, int left) {
    return closeLeft(view, left) - BUTTON_SIZE + 1;
  }

  /** How far a pin can move along a side of the screen. */
  private static int room(int screen, int own) {
    return screen - own - MARGIN * 2;
  }

  private int left(int index, int screenWidth) {
    View view = views[index];
    return MARGIN + view.pinned.pin().left(room(screenWidth, view.width));
  }

  private int top(int index, int screenHeight) {
    View view = views[index];
    return MARGIN + view.pinned.pin().top(room(screenHeight, view.height));
  }

  private static boolean inside(int x, int y, int left, int top, int width, int height) {
    return x >= left && x < left + width && y >= top && y < top + height;
  }

  /** The topmost pin under a GUI point, or {@link #NONE}. */
  private int viewAt(int x, int y, int screenWidth, int screenHeight) {
    for (int index = views.length - 1; index >= 0; index--) {
      View view = views[index];
      if (inside(
          x, y, left(index, screenWidth), top(index, screenHeight), view.width, view.height)) {
        return index;
      }
    }
    return NONE;
  }

  /**
   * @return whether a pin took the click, so the screen under it must not
   */
  private boolean clicked(Minecraft minecraft, Screen screen, MouseButtonEvent event) {
    int x = (int) event.x();
    int y = (int) event.y();
    int index = viewAt(x, y, screen.width, screen.height);
    if (index == NONE) {
      return false;
    }
    if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !store.editable()) {
      return true;
    }
    View view = views[index];
    int left = left(index, screen.width);
    int top = top(index, screen.height);
    if (inside(x, y, closeLeft(view, left), top, BUTTON_SIZE, BUTTON_SIZE)) {
      change(minecraft, view.pinned, null);
    } else if (inside(x, y, clearLeft(view, left), top, BUTTON_SIZE, BUTTON_SIZE)) {
      Pin pin = view.pinned.pin();
      change(minecraft, view.pinned, pin.withPaper(pin.paper().flipped(settings.pinsClear())));
    } else {
      dragged = index;
      grabX = x - left;
      grabY = y - top;
    }
    return true;
  }

  private boolean released(Minecraft minecraft, Screen screen, MouseButtonEvent event) {
    if (dragged == NONE || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
      return false;
    }
    int index = dragged;
    dragged = NONE;
    if (index < views.length) {
      View view = views[index];
      Pin pin =
          Pin.at(
                  (int) event.x() - grabX - MARGIN,
                  (int) event.y() - grabY - MARGIN,
                  room(screen.width, view.width),
                  room(screen.height, view.height))
              .withPaper(view.pinned.pin().paper());
      if (!pin.equals(view.pinned.pin())) {
        change(minecraft, view.pinned, pin);
      }
    }
    return true;
  }

  private void change(Minecraft minecraft, Pinned pinned, @Nullable Pin pin) {
    store.update(store.notebook().withPin(pinned, pin));
    store.saveIfDirty(minecraft);
  }

  // ---------------------------------------------------------------------------------------------
  // Layout: when the notebook changes, never per frame.

  private void layOut(Font font, Notebook notebook) {
    List<View> next = new ArrayList<>();
    for (Pinned pinned : notebook.pinned()) {
      View view =
          switch (pinned) {
            case Pinned.OfCard card ->
                cardView(font, card, card.card(), notebook.place(card.card().place()), spot);
            case Pinned.OfNote note -> noteView(font, note);
            case Pinned.OfItem item -> itemView(font, item, notebook);
          };
      if (view != null) {
        next.add(view);
      }
    }
    if (next.size() != views.length) {
      dragged = NONE; // It may be another one now.
    }
    views = next.toArray(NO_VIEWS);
    laidOut = notebook;
    liveStamp = live.stamp();
  }

  /** A place or something shared, or null while the server has not told what it says. */
  private @Nullable View itemView(Font font, Pinned.OfItem pinned, Notebook notebook) {
    ItemRef ref = pinned.ref();
    if (!ref.live()) {
      Place own = notebook.place(ref.item());
      return own == null ? null : placeView(font, pinned, own, spot);
    }
    Followed now = live.now(ref);
    if (now == null) {
      return null;
    }
    Card card = now.card();
    Place place = now.place();
    if (card != null) {
      return cardView(font, pinned, card, place, spot);
    }
    return place == null ? null : placeView(font, pinned, place, spot);
  }

  private static View cardView(
      Font font, Pinned pinned, Card card, @Nullable Place place, PlayerSpot spot) {
    CardView view =
        BoardView.cardView(font, Team.NOBODY, card, subtasks(card), place, "", false, CARD_WIDTH);
    return new View(pinned, CARD_WIDTH, view.height()) {
      private FormattedCharSequence distance = FormattedCharSequence.EMPTY;
      private int stamp = spot.stamp() - 1;

      @Override
      void extract(GuiGraphicsExtractor graphics, int left, int top, boolean clear) {
        if (place != null && stamp != spot.stamp()) {
          stamp = spot.stamp();
          distance = BoardView.distance(font, spot, place, view);
        }
        BoardView.extractCard(
            graphics, font, view, distance, left, top, false, BoardView.NO_BOX, clear);
      }
    };
  }

  /** A slip of paper: icon, name, distance (or the dimension, from another one), coordinates. */
  private static View placeView(Font font, Pinned pinned, Place place, PlayerSpot spot) {
    ItemStack icon = Looks.icon(place.icon());
    Dye dye = place.color();
    int strip = dye == null ? 0 : Looks.color(dye);
    int indent = PLACE_STRIP + PLACE_PADDING + (icon.isEmpty() ? 0 : PLACE_ICON + PLACE_PADDING);
    // As wide as any distance needs, so walking neither cuts it nor changes the slip's size.
    int width = Math.max(CARD_WIDTH, indent + PlayerSpot.widestDistance(font) + PLACE_PADDING);
    int room = width - indent - PLACE_PADDING;
    FormattedCharSequence name = NotebookScreen.fit(font, place.name(), room);
    FormattedCharSequence position =
        NotebookScreen.fit(font, Looks.coordinates(place.x(), place.y(), place.z()), room);
    return new View(pinned, width, PLACE_HEIGHT) {
      private FormattedCharSequence distance = FormattedCharSequence.EMPTY;
      private int stamp = spot.stamp() - 1;

      @Override
      void extract(GuiGraphicsExtractor graphics, int left, int top, boolean clear) {
        if (stamp != spot.stamp()) {
          stamp = spot.stamp();
          Component away = spot.distanceTo(place);
          Component line = away == null ? Looks.dimension(place.dimension()) : away;
          distance = NotebookScreen.fit(font, line.getString(), room);
        }
        if (clear) {
          BookLook.clearSlip(graphics, left, top, left + width, top + PLACE_HEIGHT);
        } else {
          BookLook.slip(graphics, left, top, left + width, top + PLACE_HEIGHT, 0, false);
        }
        if (strip != 0) {
          graphics.fill(left + 1, top + 1, left + 1 + PLACE_STRIP, top + PLACE_HEIGHT - 1, strip);
        }
        if (!icon.isEmpty()) {
          graphics.item(
              icon, left + PLACE_STRIP + PLACE_PADDING, top + (PLACE_HEIGHT - PLACE_ICON) / 2);
        }
        int x = left + indent;
        int y = top + PLACE_PADDING;
        graphics.text(font, name, x, y, BookLook.ink(), false);
        graphics.text(font, distance, x, y + LINE_HEIGHT, BookLook.greenInk(), false);
        graphics.text(font, position, x, y + LINE_HEIGHT * 2, BookLook.fadedInk(), false);
      }
    };
  }

  /** All of a card's subtasks if they are few; else the first ones still to do. */
  private static List<Subtask> subtasks(Card card) {
    List<Subtask> all = card.subtasks();
    if (all.size() <= MAX_SUBTASKS) {
      return all;
    }
    return all.stream().filter(subtask -> !subtask.done()).limit(MAX_SUBTASKS).toList();
  }

  private static View noteView(Font font, Pinned.OfNote pinned) {
    StickyNote note = pinned.note();
    List<FormattedCharSequence> lines = NotesView.lines(font, note.text(), MAX_NOTE_LINES);
    int color = Looks.color(note.color());
    int band = NotesView.darker(color);
    int ink = Looks.textColorOn(note.color());
    int height = NotesView.heightOf(lines.size());
    return new View(pinned, NotesView.NOTE_WIDTH, height) {
      @Override
      void extract(GuiGraphicsExtractor graphics, int left, int top, boolean clear) {
        NotesView.extractNote(
            graphics,
            font,
            left,
            top,
            height,
            color,
            band,
            ink,
            lines,
            NotesView.ALL_LINES,
            false,
            clear);
      }
    };
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** GUI position of a pin's see-through button. */
  int[] clearButton(Minecraft minecraft, int index) {
    int[] pin = bounds(minecraft)[index];
    return new int[] {clearLeft(views[index], pin[0]) + BUTTON_SIZE / 2, pin[1] + BUTTON_SIZE / 2};
  }

  /** Left, top, width and height of each pin on a screen of that size. */
  int[][] bounds(Minecraft minecraft) {
    if (!visible(minecraft)) {
      return new int[0][];
    }
    int width = minecraft.getWindow().getGuiScaledWidth();
    int height = minecraft.getWindow().getGuiScaledHeight();
    int[][] bounds = new int[views.length][];
    for (int index = 0; index < views.length; index++) {
      View view = views[index];
      bounds[index] = new int[] {left(index, width), top(index, height), view.width, view.height};
    }
    return bounds;
  }
}
