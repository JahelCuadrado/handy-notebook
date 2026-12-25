package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Look;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * The notebook's look: an open leather book with light or dark pages, or plain panels like
 * vanilla's menus, as the player chose ({@link SettingsStore}); all share every size and position.
 * The colours of the notebook's screens and the textures they share are here, so the sections only
 * say what they draw. Textures come from {@code tools/make_textures.py}.
 *
 * <p>Cost: the background is 3 textures (page, fold, cover) in place of vanilla's blurred world.
 * The cover is nine-sliced and repeats its leather, a quad every 96 px, over the see-through middle
 * too: some 55 quads in a 640x360 GUI. A card's paper is 2 quads, a place's 3 (a nine-sliced
 * texture took three times as long to draw with 200 places). Nothing here keeps or makes objects
 * per frame beyond vanilla's own render states.
 */
final class BookLook {
  private static boolean book = true;
  private static Pages pages = Pages.LIGHT;

  // The plain look's panels.
  private static final int PANEL = 0xB0202020;
  private static final int PANEL_HOVER = 0xB0383838;
  private static final int PANEL_CARD = 0xFF3C3C3C;
  private static final int PANEL_CARD_DONE = 0xFF2C2C2C;
  private static final int PANEL_CARD_HOVER = 0xFF4E4E4E;
  private static final int PANEL_CARD_BORDER = 0xFF5A5A5A;
  private static final int PANEL_FIELD = 0xFF000000;
  private static final int PANEL_FIELD_BORDER = 0xFFA0A0A0;
  private static final int PANEL_SIDEBAR = 0xD0101010;

  private static final Identifier NOTE_CORNER = texture("note_corner");
  private static final Identifier BOOKMARK = sprite("bookmark");

  /** The square the open section's arrow is drawn in. */
  static final int ARROW_SIZE = 5;

  /** The plain look's corkboard, darkened so coloured notes stand out. */
  private static final Identifier PLANKS =
      Identifier.withDefaultNamespace("textures/block/spruce_planks.png");

  private static final int PLANKS_SIZE = 16;
  private static final int PLANKS_TINT = 0xFFA8A8A8;

  private static final int PAGE_SIZE = 128;
  private static final int SLIP_SIZE = 128;

  /** From where one slip's paper starts to where the next one's does. */
  private static final int SLIP_STEP = 37;

  /** The leather around the pages: what the page has to leave free at every side. */
  static final int EDGE = 5;

  private static final int NOTE_CORNER_SIZE = 8;

  /** The page starts under the cover, whose cut corners stay see-through. */
  private static final int PAGE_INSET = 2;

  private static final int GUTTER_WIDTH = 32;
  private static final int GUTTER_HEIGHT = 24;
  private static final int DOTS_SIZE = 16;

  /** The shadow a paper throws at its right and its foot, outside its own size. */
  static final int PAPER_SHADOW = 2;

  private static final int CARD_WIDTH = 116;
  private static final int CARD_TEXTURE_WIDTH = CARD_WIDTH + PAPER_SHADOW;

  private static final int CARD_TEXTURE_HEIGHT = 256;
  private static final int CARD_EDGE = 4;
  private static final int CARD_BODY = CARD_TEXTURE_HEIGHT - CARD_EDGE * 2;

  private static final int BOOKMARK_HEIGHT = 18;
  private static final int WHITE = 0xFFFFFFFF;

  /** How much of a see-through paper is left: less, and its ink is lost over a dark world. */
  private static final int CLEAR_ALPHA = 0xA6;

  private static final int ALPHA_SHIFT = 24;
  private static final int RGB = 0xFFFFFF;

  private BookLook() {}

  /** The textures that change with the colour of the pages. */
  private enum Pages {
    LIGHT(""),
    DARK("dark/");

    private final Identifier page;
    private final Identifier gutter;
    private final Identifier card;
    private final Identifier dots;
    private final Identifier slip;
    private final Identifier cover;
    private final Identifier column;
    private final WidgetSprites button;

    Pages(String folder) {
      page = texture(folder + "page");
      gutter = texture(folder + "gutter");
      card = texture(folder + "card");
      dots = texture(folder + "dots");
      slip = texture(folder + "slip");
      cover = sprite(folder + "cover");
      column = sprite(folder + "column");
      button =
          new WidgetSprites(
              sprite(folder + "button"),
              sprite(folder + "button_disabled"),
              sprite(folder + "button_highlighted"));
    }
  }

  /** Chooses the look: the open book with light or dark pages, or plain dark panels. */
  static void use(Look look) {
    book = look != Look.PLAIN;
    pages = look == Look.DARK_BOOK ? Pages.DARK : Pages.LIGHT;
  }

  /** Whether things are drawn on dark paper or panels. */
  static boolean dark() {
    return !book || pages == Pages.DARK;
  }

  private static int pick(int light, int dark, int plain) {
    return !book ? plain : pages == Pages.DARK ? dark : light;
  }

  /** The paper of a button of the book. */
  static WidgetSprites buttonPaper() {
    return pages.button;
  }

  static boolean isBook() {
    return book;
  }

  /** Whether text outside cards has vanilla's shadow: over the world, but not in ink on paper. */
  static boolean textShadow() {
    return !book;
  }

  // Every colour: on the book's paper (inks dark enough to read on a page and on a card), on its
  // dark paper, then on the plain look's dark panels.

  static int ink() {
    return pick(0xFF35241A, 0xFFEADFC8, 0xFFFFFFFF);
  }

  static int fadedInk() {
    return pick(0xFF6B573F, 0xFFC8B89C, 0xFFA8A8A8);
  }

  static int doneInk() {
    return pick(0xFF6E5D45, 0xFFA39378, 0xFF8C8C8C);
  }

  static int disabledInk() {
    return pick(0xFF7A6848, 0xFF8C7D66, 0xFF707070);
  }

  static int blueInk() {
    return pick(0xFF1F4F86, 0xFF92C4F2, 0xFF9FD8FF);
  }

  /** "+ New …" and "+ Add card": quiet until the mouse is over them. */
  static int addInk(boolean active, boolean hovered) {
    if (!active) {
      return disabledInk();
    }
    return hovered ? blueInk() : fadedInk();
  }

  static int greenInk() {
    return pick(0xFF2C6A28, 0xFF93D283, 0xFF7FD87F);
  }

  static int tealInk() {
    return pick(0xFF17644C, 0xFF80D2B2, 0xFF7FD8A8);
  }

  static int purpleInk() {
    return pick(0xFF70308C, 0xFFD6A8EE, 0xFFE0A0FF);
  }

  static int redInk() {
    return pick(0xFFA3201C, 0xFFFF8E7C, 0xFFFF7070);
  }

  static int amberInk() {
    return pick(0xFF9A4E00, 0xFFF2B65C, 0xFFFFD84A);
  }

  static int headingInk() {
    return pick(0xFF7A2A1C, 0xFFE8B486, 0xFFFFE08A);
  }

  /** A dialog's title. */
  static int titleInk() {
    return pick(0xFF7A2A1C, 0xFFE8B486, 0xFFFFFFFF);
  }

  static int iconInk() {
    return pick(0xFF8A7354, 0xFFA08C6C, 0xFF909090);
  }

  /** Where what is dragged would go. */
  static int dropInk() {
    return pick(0xFFA3201C, 0xFFFF8E7C, 0xFFFFD84A);
  }

  /** Around the colour chosen. */
  static int chosenInk() {
    return pick(0xFFA3201C, 0xFFFFD27A, 0xFFFFFFFF);
  }

  /** Text on the open section's ribbon. */
  static int ribbonText() {
    return pick(0xFFFFF1D2, 0xFFFFF1D2, 0xFFFFFFFF);
  }

  /** A wash over the page: the row pointed at. */
  static int hoverWash() {
    return pick(0x1E5A3414, 0x18FFE6C0, 0x40FFFFFF);
  }

  static int selectedWash() {
    return pick(0x385A3414, 0x2CFFE6C0, 0x60FFFFFF);
  }

  static int chosenWash() {
    return pick(0x505A3414, 0x44FFE6C0, 0x80FFFFFF);
  }

  /** Under a dialog's list. */
  static int listWash() {
    return pick(0x1E5A3414, 0x50000000, 0x80000000);
  }

  static int scrollBar() {
    return pick(0x90583C20, 0x90C8A878, 0x80FFFFFF);
  }

  static int rule() {
    return pick(0x90684C2E, 0x70B89A70, 0x40FFFFFF);
  }

  static int shadow() {
    return pick(0x46301408, 0x70000000, 0x60000000);
  }

  static int noIconTint() {
    return pick(0x90604A34, 0x90C8B090, 0x70FFFFFF);
  }

  /** Over a faded item: a button's own colour, mostly opaque. */
  static int buttonWash() {
    return pick(0xA0F6EBD0, 0xA04E4037, 0xA0707070);
  }

  /** A small piece of paper. */
  static int slip() {
    return pick(0xFFF6ECD4, 0xFF221C1A, 0xFF3C3C3C);
  }

  /** The paper of the box being written in. */
  private static int slipLit() {
    return pick(0xFFFFFAEC, 0xFF1A1514, PANEL_FIELD);
  }

  static int slipBorder() {
    return pick(0xFFB59A6C, 0xFF86704F, 0xFF000000);
  }

  private static int cardTint() {
    return pick(0xFFFAF5EC, 0xFFD8D4D0, WHITE);
  }

  private static int cardDoneTint() {
    return pick(0xFFE4DACA, 0xFFAEA8A2, WHITE);
  }

  private static Identifier texture(String name) {
    return Identifier.fromNamespaceAndPath("handynotebook", "textures/gui/" + name + ".png");
  }

  private static Identifier sprite(String name) {
    return Identifier.fromNamespaceAndPath("handynotebook", name);
  }

  /**
   * The open book, filling the window; in the plain look only the sidebar's panel, over the
   * background the screen draws.
   *
   * @param fold where the two pages meet
   */
  static void book(GuiGraphicsExtractor graphics, int width, int height, int fold) {
    if (!book) {
      graphics.fill(0, 0, fold, height, PANEL_SIDEBAR);
      return;
    }
    page(graphics, width, height);
    tile(
        graphics,
        pages.gutter,
        fold - GUTTER_WIDTH / 2,
        PAGE_INSET,
        0,
        0,
        GUTTER_WIDTH,
        height - PAGE_INSET * 2,
        GUTTER_WIDTH,
        GUTTER_HEIGHT,
        WHITE);
    cover(graphics, width, height);
  }

  /** A single page filling the window, for the dialogs. */
  static void sheet(GuiGraphicsExtractor graphics, int width, int height) {
    page(graphics, width, height);
    cover(graphics, width, height);
  }

  private static void page(GuiGraphicsExtractor graphics, int width, int height) {
    tile(
        graphics,
        pages.page,
        PAGE_INSET,
        PAGE_INSET,
        0,
        0,
        width - PAGE_INSET * 2,
        height - PAGE_INSET * 2,
        PAGE_SIZE,
        PAGE_SIZE,
        WHITE);
  }

  private static void cover(GuiGraphicsExtractor graphics, int width, int height) {
    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, pages.cover, 0, 0, width, height);
  }

  /**
   * Vanilla draws labels in white with a shadow, unless their style says otherwise; the plain look
   * leaves them so.
   */
  static Component inked(Component text, int ink) {
    return !book ? text : text.copy().withStyle(style -> style.withColor(ink).withoutShadow());
  }

  /** Centred text. */
  static void centred(
      GuiGraphicsExtractor graphics, Font font, Component text, int centre, int y, int ink) {
    graphics.text(font, text, centre - font.width(text) / 2, y, ink, textShadow());
  }

  static void centred(
      GuiGraphicsExtractor graphics,
      Font font,
      FormattedCharSequence text,
      int centre,
      int y,
      int ink) {
    graphics.text(font, text, centre - font.width(text) / 2, y, ink, textShadow());
  }

  /** The paper a text box is written on. */
  static void field(
      GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, boolean focused) {
    int border = focused ? titleInk() : book ? slipBorder() : PANEL_FIELD_BORDER;
    int fill = !book ? PANEL_FIELD : focused ? slipLit() : slip();
    graphics.fill(left, top, right, bottom, border);
    graphics.fill(left + 1, top + 1, right - 1, bottom - 1, fill);
  }

  /** {@link #field} for a vanilla text area made without its own background; drawn before it. */
  static Renderable fieldBehind(AbstractWidget area) {
    return (graphics, mouseX, mouseY, partialTick) ->
        field(
            graphics,
            area.getX(),
            area.getY(),
            area.getRight(),
            area.getBottom(),
            area.isFocused());
  }

  /** The colour of a paper, as it is or see-through. */
  static int paper(int color, boolean clear) {
    return clear
        ? (color >>> ALPHA_SHIFT) * CLEAR_ALPHA / 0xFF << ALPHA_SHIFT | color & RGB
        : color;
  }

  /** The turned-up corner of a note, which ends at {@code right} and {@code bottom}. */
  static void noteCorner(GuiGraphicsExtractor graphics, int right, int bottom, boolean clear) {
    if (!book) {
      return;
    }
    tile(
        graphics,
        NOTE_CORNER,
        right - NOTE_CORNER_SIZE,
        bottom - NOTE_CORNER_SIZE,
        0,
        0,
        NOTE_CORNER_SIZE,
        NOTE_CORNER_SIZE,
        NOTE_CORNER_SIZE,
        NOTE_CORNER_SIZE,
        paper(WHITE, clear));
  }

  /** The ribbon of the open section, coming out of the cover. */
  static void bookmark(GuiGraphicsExtractor graphics, int x, int y, int width, int rowHeight) {
    if (!book) {
      graphics.fill(x, y, x + width, y + rowHeight, selectedWash());
      return;
    }
    graphics.blitSprite(
        RenderPipelines.GUI_TEXTURED,
        BOOKMARK,
        x,
        y + (rowHeight - BOOKMARK_HEIGHT) / 2,
        width,
        BOOKMARK_HEIGHT);
  }

  /**
   * The arrow of the open section, on its ribbon: down with its rows shown, right with them put
   * away. Three fills.
   */
  static void arrow(GuiGraphicsExtractor graphics, int x, int y, boolean down) {
    int color = ribbonText();
    for (int step = 0; step <= ARROW_SIZE / 2; step++) {
      int from = step;
      int to = ARROW_SIZE - step;
      if (down) {
        graphics.fill(x + from, y + 1 + step, x + to, y + 2 + step, color);
      } else {
        graphics.fill(x + 1 + step, y + from, x + 2 + step, y + to, color);
      }
    }
  }

  /** A big sheet on the page, its shadow past its right side and over its foot. */
  static void column(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
    if (!book) {
      graphics.fill(x, y, x + width, y + height, PANEL);
      return;
    }
    graphics.blitSprite(
        RenderPipelines.GUI_TEXTURED, pages.column, x, y, width + PAPER_SHADOW, height);
  }

  /** What notes are stuck on: a sheet with a grid of dots, or planks; it moves with the view. */
  static void corkboard(
      GuiGraphicsExtractor graphics,
      int x,
      int y,
      int scrollX,
      int scrollY,
      int width,
      int height) {
    if (!book) {
      tile(
          graphics,
          PLANKS,
          x,
          y,
          scrollX,
          scrollY,
          width,
          height,
          PLANKS_SIZE,
          PLANKS_SIZE,
          PLANKS_TINT);
      return;
    }
    column(graphics, x, y, width, height);
    tile(
        graphics,
        pages.dots,
        x,
        y,
        scrollX,
        scrollY,
        width,
        height - PAPER_SHADOW,
        DOTS_SIZE,
        DOTS_SIZE,
        WHITE);
  }

  /** A card's slip of paper, as wide as its texture; a card taller than it repeats the middle. */
  static void card(
      GuiGraphicsExtractor graphics,
      int x,
      int y,
      int height,
      boolean hovered,
      boolean done,
      boolean clear) {
    if (!book) {
      int fill = hovered ? PANEL_CARD_HOVER : done ? PANEL_CARD_DONE : PANEL_CARD;
      graphics.fill(x, y, x + CARD_WIDTH, y + height, paper(fill, clear));
      graphics.outline(x, y, CARD_WIDTH, height, PANEL_CARD_BORDER);
      return;
    }
    int tint = paper(hovered ? WHITE : done ? cardDoneTint() : cardTint(), clear);
    int foot = y + height - CARD_EDGE + PAPER_SHADOW;
    cardPart(
        graphics, x, y, 0, Math.min(height + PAPER_SHADOW, CARD_TEXTURE_HEIGHT) - CARD_EDGE, tint);
    for (int top = y + CARD_EDGE + CARD_BODY; top < foot; top += CARD_BODY) {
      cardPart(graphics, x, top, CARD_EDGE, Math.min(CARD_BODY, foot - top), tint);
    }
    cardPart(graphics, x, foot, CARD_TEXTURE_HEIGHT - CARD_EDGE, CARD_EDGE, tint);
  }

  /** The paper again over a part of a card the mouse is on, to draw something there cleanly. */
  static void cardPatch(
      GuiGraphicsExtractor graphics, int cardX, int cardY, int x, int y, int width, int height) {
    if (!book) {
      graphics.fill(x, y, x + width, y + height, PANEL_CARD_HOVER);
      return;
    }
    tile(
        graphics,
        pages.card,
        x,
        y,
        x - cardX,
        y - cardY,
        width,
        height,
        CARD_TEXTURE_WIDTH,
        CARD_TEXTURE_HEIGHT,
        WHITE);
  }

  private static void cardPart(
      GuiGraphicsExtractor graphics, int x, int y, int v, int height, int tint) {
    tile(
        graphics,
        pages.card,
        x,
        y,
        0,
        v,
        CARD_TEXTURE_WIDTH,
        height,
        CARD_TEXTURE_WIDTH,
        CARD_TEXTURE_HEIGHT,
        tint);
  }

  /**
   * A slip of the cards' paper of any size, its shadow outside.
   *
   * @param seed which part of the paper it is, so that a list does not look stamped
   */
  static void slip(
      GuiGraphicsExtractor graphics,
      int left,
      int top,
      int right,
      int bottom,
      int seed,
      boolean hovered) {
    if (!book) {
      graphics.fill(left, top, right, bottom, hovered ? PANEL_HOVER : PANEL);
      return;
    }
    graphics.fill(
        left + PAPER_SHADOW,
        top + PAPER_SHADOW,
        right + PAPER_SHADOW,
        bottom + PAPER_SHADOW,
        shadow());
    graphics.fill(left, top, right, bottom, slipBorder());
    tile(
        graphics,
        pages.slip,
        left + 1,
        top + 1,
        seed * SLIP_STEP,
        seed * SLIP_STEP,
        right - left - 2,
        bottom - top - 2,
        SLIP_SIZE,
        SLIP_SIZE,
        hovered ? WHITE : cardTint());
  }

  /** {@link #slip} with the world showing through it: one layer, so nothing adds up under it. */
  static void clearSlip(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
    if (!book) {
      graphics.fill(left, top, right, bottom, paper(PANEL, true));
      return;
    }
    graphics.outline(left, top, right - left, bottom - top, slipBorder());
    tile(
        graphics,
        pages.slip,
        left + 1,
        top + 1,
        0,
        0,
        right - left - 2,
        bottom - top - 2,
        SLIP_SIZE,
        SLIP_SIZE,
        paper(cardTint(), true));
  }

  /** Draws a texture at its own size, repeating it past its edges. */
  private static void tile(
      GuiGraphicsExtractor graphics,
      Identifier texture,
      int x,
      int y,
      int u,
      int v,
      int width,
      int height,
      int textureWidth,
      int textureHeight,
      int tint) {
    graphics.blit(
        RenderPipelines.GUI_TEXTURED,
        texture,
        x,
        y,
        u,
        v,
        width,
        height,
        textureWidth,
        textureHeight,
        tint);
  }
}
