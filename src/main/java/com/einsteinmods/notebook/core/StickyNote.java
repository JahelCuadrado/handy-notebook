package com.einsteinmods.notebook.core;

import org.jspecify.annotations.Nullable;

/**
 * A sticky note of the corkboard: a text of several lines, a colour and where its top-left corner
 * sits on the board (content pixels from the board's top-left, kept between 0 and {@link
 * NotebookLimits#MAX_NOTE_POSITION}). Built cleaned, so every note in memory is valid: a missing
 * colour (null, as data from elsewhere may carry) becomes {@link #DEFAULT_COLOR}. It can be pinned
 * to the game screen, as a {@link Card} can.
 */
public record StickyNote(String text, Dye color, int x, int y, @Nullable Pin pin) {
  /** The colour of a new note. */
  public static final Dye DEFAULT_COLOR = Dye.YELLOW;

  public StickyNote {
    if (color == null) {
      color = DEFAULT_COLOR;
    }
    text = NotebookLimits.noteText(text);
    x = NotebookLimits.notePosition(x);
    y = NotebookLimits.notePosition(y);
  }

  /** A note not pinned to the game screen. */
  public StickyNote(String text, Dye color, int x, int y) {
    this(text, color, x, y, null);
  }

  /** The same note pinned to the game screen there, or not (null). */
  public StickyNote withPin(@Nullable Pin newPin) {
    return new StickyNote(text, color, x, y, newPin);
  }

  public StickyNote at(int newX, int newY) {
    return new StickyNote(text, color, newX, newY, pin);
  }
}
