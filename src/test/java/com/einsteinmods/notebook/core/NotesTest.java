package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class NotesTest {
  private static final StickyNote FIRST = new StickyNote("first", Dye.YELLOW, 10, 10);
  private static final StickyNote SECOND = new StickyNote("second", Dye.LIME, 50, 60);

  @Test
  void addsEditsAndRemovesNotes() {
    NoteBoard board = NoteBoard.FIRST.withNoteAdded(FIRST).withNoteAdded(SECOND);
    assertEquals(List.of(FIRST, SECOND), board.notes());
    StickyNote edited = new StickyNote("edited", Dye.RED, 10, 10);
    assertEquals(List.of(edited, SECOND), board.withNoteReplaced(0, edited).notes());
    assertEquals(List.of(SECOND), board.withNoteRemoved(0).notes());
  }

  @Test
  void aMovedNoteKeepsItsPlaceAndGoesOnTop() {
    NoteBoard board = NoteBoard.FIRST.withNoteAdded(FIRST).withNoteAdded(SECOND);
    NoteBoard moved = board.withNoteMoved(0, 200, 120);
    assertEquals(List.of(SECOND, new StickyNote("first", Dye.YELLOW, 200, 120)), moved.notes());
    assertEquals(
        NotebookLimits.MAX_NOTE_POSITION,
        board.withNoteMoved(1, 0, Integer.MAX_VALUE).notes().get(1).y());
  }

  @Test
  void stopsAddingNotesAtTheLimits() {
    NoteBoard full = new NoteBoard("", "", Collections.nCopies(NotebookLimits.MAX_NOTES, FIRST));
    Notebook notebook = new Notebook(List.of(), List.of(full, NoteBoard.FIRST));
    assertFalse(notebook.canAddNote(0), "that corkboard is full");
    assertSame(notebook, notebook.withNoteAdded(0, SECOND));
    assertTrue(notebook.canAddNote(1), "another one is not");
    int boards = NotebookLimits.MAX_NOTES_PER_NOTEBOOK / NotebookLimits.MAX_NOTES;
    List<NoteBoard> all = new ArrayList<>(Collections.nCopies(boards, full));
    all.add(NoteBoard.FIRST);
    assertFalse(new Notebook(List.of(), all).canAddNote(boards), "the notebook is full");
  }

  @Test
  void aNotebookAlwaysHasACorkboard() {
    assertEquals(List.of(NoteBoard.FIRST), Notebook.EMPTY.noteBoards());
    Notebook two = Notebook.EMPTY.withNoteBoardAdded(new NoteBoard("Trips", "", List.of(FIRST)));
    assertEquals(2, two.noteBoards().size());
    assertEquals(List.of(NoteBoard.FIRST), two.withNoteBoardRemoved(1).noteBoards());
    Notebook none = two.withNoteBoardRemoved(0).withNoteBoardRemoved(0);
    assertEquals(List.of(NoteBoard.FIRST), none.noteBoards(), "deleting the last leaves a new one");
  }

  @Test
  void notesGoToTheirOwnCorkboard() {
    Notebook two = Notebook.EMPTY.withNoteBoardAdded(new NoteBoard("Trips", "", List.of()));
    Notebook next = two.withNoteAdded(1, FIRST);
    assertEquals(List.of(), next.noteBoards().get(0).notes());
    assertEquals(List.of(FIRST), next.noteBoards().get(1).notes());
  }

  @Test
  void stopsAddingCorkboardsAtTheLimit() {
    Notebook notebook = Notebook.EMPTY;
    while (notebook.canAddNoteBoard()) {
      notebook = notebook.withNoteBoardAdded(NoteBoard.FIRST);
    }
    assertEquals(NotebookLimits.MAX_NOTE_BOARDS, notebook.noteBoards().size());
    assertSame(notebook, notebook.withNoteBoardAdded(NoteBoard.FIRST));
  }

  @Test
  void aNewLookKeepsTheNotesAndIsCleaned() {
    NoteBoard board = NoteBoard.FIRST.withNoteAdded(FIRST).withLook("Trips", "minecraft:map");
    assertEquals(new NoteBoard("Trips", "minecraft:map", List.of(FIRST)), board);
    assertEquals("", board.withLook("Trips", "../../etc").icon());
  }

  @Test
  void boardChangesKeepTheNotesAndNoteChangesKeepTheBoards() {
    Notebook notebook = Notebook.EMPTY.withNoteAdded(0, FIRST).withBoardAdded("B");
    notebook = notebook.withBoardReplaced(0, Board.named("D"));
    List<NoteBoard> notes = List.of(NoteBoard.FIRST.withNoteAdded(FIRST));
    assertEquals(notes, notebook.noteBoards());
    assertEquals(notes, notebook.withBoardAdded("E").withBoardRemoved(0).noteBoards());
    assertEquals(
        List.of(Board.named("D")), notebook.withNoteBoardReplaced(0, NoteBoard.FIRST).boards());
  }
}
