package com.einsteinmods.notebook.core;

/**
 * A sticky note of the corkboard: a text of several lines, a colour and where its top-left corner
 * sits on the board (content pixels from the board's top-left, kept between 0 and {@link
 * NotebookLimits#MAX_NOTE_POSITION}). Built cleaned, so every note in memory is valid: a missing
 * colour (null, as data from elsewhere may carry) becomes {@link #DEFAULT_COLOR}.
 */
public record StickyNote(String text, Dye color, int x, int y) {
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

  public StickyNote at(int newX, int newY) {
    return new StickyNote(text, color, newX, newY);
  }
}
