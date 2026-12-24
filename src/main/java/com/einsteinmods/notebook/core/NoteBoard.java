package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;

/**
 * A corkboard: its sticky notes, bottom to top (the last one is drawn over the others), a name and
 * an icon (an item id, empty for none). A blank name is the first corkboard's: the screen calls it
 * "Notes" in the player's language. Immutable; a note beyond {@link NotebookLimits#MAX_NOTES} is
 * not added; a bad index throws.
 */
public record NoteBoard(String title, String icon, List<StickyNote> notes) {
  /** What a notebook always has at least: one corkboard, without a name of its own. */
  public static final NoteBoard FIRST = new NoteBoard("", "", List.of());

  public NoteBoard {
    title = NotebookLimits.title(title);
    icon = NotebookLimits.itemId(icon);
    notes = List.copyOf(notes);
  }

  public NoteBoard withLook(String newTitle, String newIcon) {
    return new NoteBoard(newTitle, newIcon, notes);
  }

  public boolean canAddNote() {
    return notes.size() < NotebookLimits.MAX_NOTES;
  }

  /** Adds a note on top of the others, unless the corkboard is full. */
  public NoteBoard withNoteAdded(StickyNote note) {
    if (!canAddNote()) {
      return this;
    }
    List<StickyNote> next = new ArrayList<>(notes);
    next.add(note);
    return new NoteBoard(title, icon, next);
  }

  public NoteBoard withNoteReplaced(int note, StickyNote replacement) {
    List<StickyNote> next = new ArrayList<>(notes);
    next.set(note, replacement);
    return new NoteBoard(title, icon, next);
  }

  public NoteBoard withNoteRemoved(int note) {
    List<StickyNote> next = new ArrayList<>(notes);
    next.remove(note);
    return new NoteBoard(title, icon, next);
  }

  /** Moves a note to {@code x, y} and puts it on top of the others, as when it is dropped. */
  public NoteBoard withNoteMoved(int note, int x, int y) {
    List<StickyNote> next = new ArrayList<>(notes);
    next.add(next.remove(note).at(x, y));
    return new NoteBoard(title, icon, next);
  }
}
