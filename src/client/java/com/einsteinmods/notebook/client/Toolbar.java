package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.ButtonFlow;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * The buttons over a section, each wide enough for its whole text (vanilla slides a longer one to
 * and fro, {@code AbstractWidget#extractScrollingStringOverContents}); the ones that do not fit
 * beside the title go to rows under it ({@link ButtonFlow}). Made by a section's {@code init}.
 */
final class Toolbar {
  static final int BUTTON_Y = 7;
  static final int BUTTON_HEIGHT = 20;
  static final int GAP = 4;
  private static final int ROW_STRIDE = 22;

  /** Vanilla's 2 px margins, and a little air. */
  private static final int TEXT_PADDING = 10;

  private final Font font;
  private final List<Button> buttons = new ArrayList<>();
  private final List<Integer> widths = new ArrayList<>();
  private int titleRight;

  Toolbar(Font font) {
    this.font = font;
  }

  /** The width at which a button shows the longest of these texts whole. */
  static int width(Font font, Component... texts) {
    int width = 0;
    for (Component text : texts) {
      width = Math.max(width, font.width(text));
    }
    return width + TEXT_PADDING;
  }

  /** A text cut with "…" when it is wider than {@code room}; an empty one stays empty. */
  static String cut(Font font, String text, int room) {
    return text.isEmpty() || font.width(text) <= room
        ? text
        : font.plainSubstrByWidth(text, Math.max(0, room - font.width("…"))) + "…";
  }

  /**
   * Adds a button after the others.
   *
   * @param otherTexts what it may say later: it has room for all of them
   */
  Button add(Button button, Component... otherTexts) {
    buttons.add(button);
    widths.add(Math.max(width(font, button.getMessage()), width(font, otherTexts)));
    return button;
  }

  /**
   * Places the buttons.
   *
   * @param titleRoom what the title keeps of the first row
   * @return the bottom of the bar: where the section starts
   */
  int layOut(int left, int right, int titleRoom) {
    ButtonFlow flow =
        ButtonFlow.of(
            widths.stream().mapToInt(Integer::intValue).toArray(), left, right, GAP, titleRoom);
    titleRight = right;
    for (int index = 0; index < buttons.size(); index++) {
      Button button = buttons.get(index);
      button.setX(flow.x()[index]);
      button.setY(BUTTON_Y + flow.row()[index] * ROW_STRIDE);
      button.setWidth(flow.width()[index]);
      if (flow.row()[index] == 0) {
        titleRight = Math.min(titleRight, flow.x()[index] - GAP);
      }
    }
    return NotebookScreen.TOP_BAR_HEIGHT + (flow.rows() - 1) * ROW_STRIDE;
  }

  /** Where the title must end. */
  int titleRight() {
    return titleRight;
  }
}
