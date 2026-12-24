package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.ButtonFlow;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * Buttons side by side from edge to edge of what is over them, so that a dialog's borders line up:
 * all as wide, unless a text needs more.
 */
final class ButtonRow {
  static final int GAP = 4;

  private final int[] x;
  private final int[] width;

  /**
   * @param left where the first one starts
   * @param room from there to the end of the last one
   */
  ButtonRow(Font font, int left, int room, Component... texts) {
    int[] needed = new int[texts.length];
    for (int index = 0; index < texts.length; index++) {
      needed[index] = Toolbar.width(font, texts[index]);
    }
    width = ButtonFlow.across(needed, room, GAP);
    x = new int[texts.length];
    int at = left;
    for (int index = 0; index < x.length; index++) {
      x[index] = at;
      at += width[index] + GAP;
    }
  }

  int x(int button) {
    return x[button];
  }

  int width(int button) {
    return width[button];
  }
}
