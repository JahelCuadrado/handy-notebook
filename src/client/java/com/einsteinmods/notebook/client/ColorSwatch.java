package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Dye;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A small button filled with a dye's colour (or crossed out for "no colour"), outlined when it is
 * the one chosen (with a ring of paper, as red on a red dye would not show). Its name is the
 * tooltip and narration.
 */
final class ColorSwatch extends Button {

  private static final int GAP = 1;
  private static final int MIN_SIZE = 6;
  private static final int MAX_SIZE = 17;

  /** {@code Dye.values()} clones its array on every call: read once. */
  private static final Dye[] DYES = Dye.values();

  private final @Nullable Dye dye;
  private boolean chosen;

  /**
   * @param dye the colour, or null for "no colour"
   */
  private ColorSwatch(
      int x, int y, int width, int height, @Nullable Dye dye, Component name, OnPress onPress) {
    super(x, y, width, height, name, onPress, DEFAULT_NARRATION);
    this.dye = dye;
    setTooltip(Tooltip.create(name));
  }

  /** How high a strip of this width is: every colour is a square. */
  static int stripHeight(int width, boolean withNone) {
    int count = DYES.length + (withNone ? 1 : 0);
    return Math.clamp((width + GAP) / count - GAP, MIN_SIZE, MAX_SIZE);
  }

  /** The width under {@code room} that a strip without "no colour" fills to the last pixel. */
  static int stripWidth(int room) {
    return DYES.length * (stripHeight(room, false) + GAP) - GAP;
  }

  /**
   * Every colour in a row.
   *
   * @param none what "no colour" is called, or null without it. It comes first, as wide as it takes
   *     for the row to end where what is over and under it ends.
   */
  static List<ColorSwatch> strip(
      int x, int y, int width, @Nullable Component none, Consumer<@Nullable Dye> choose) {
    int size = stripHeight(width, none != null);
    List<ColorSwatch> strip = new ArrayList<>();
    int at = x;
    if (none != null) {
      int noneWidth = width - DYES.length * (size + GAP);
      strip.add(new ColorSwatch(x, y, noneWidth, size, null, none, button -> choose.accept(null)));
      at += noneWidth + GAP;
    }
    for (Dye dye : DYES) {
      strip.add(
          new ColorSwatch(at, y, size, size, dye, Looks.name(dye), button -> choose.accept(dye)));
      at += size + GAP;
    }
    return strip;
  }

  @Nullable Dye dye() {
    return dye;
  }

  void setChosen(boolean isChosen) {
    chosen = isChosen;
  }

  @Override
  protected void extractContents(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    int x = getX();
    int y = getY();
    int right = x + getWidth();
    int bottom = y + getHeight();
    graphics.fill(
        x,
        y,
        right,
        bottom,
        chosen
            ? BookLook.chosenInk()
            : isHoveredOrFocused() ? BookLook.ink() : BookLook.slipBorder());
    int inset = 1;
    if (chosen) {
      graphics.fill(x + 1, y + 1, right - 1, bottom - 1, BookLook.slip());
      inset = 2;
    }
    Dye shown = dye;
    graphics.fill(
        x + inset,
        y + inset,
        right - inset,
        bottom - inset,
        shown == null ? BookLook.slip() : Looks.color(shown));
    if (shown == null) {
      int slope = Math.max(1, getHeight() - 2);
      for (int step = 1; step < getWidth() - 1; step++) {
        int down = 1 + (step - 1) * slope / Math.max(1, getWidth() - 2);
        graphics.fill(x + step, y + down, x + step + 1, y + down + 1, BookLook.redInk());
      }
    }
  }
}
