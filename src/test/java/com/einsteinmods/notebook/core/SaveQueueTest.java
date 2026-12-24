package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SaveQueueTest {
  private final SaveQueue queue = new SaveQueue();
  private final List<Boolean> told = new ArrayList<>();

  @Test
  void changesMadeDuringASaveGoTogetherInTheNext() {
    assertFalse(queue.due());
    queue.changed();
    assertTrue(queue.due());
    queue.sending(1);
    queue.changed();
    queue.changed();
    assertFalse(queue.due(), "one save at a time");
    assertTrue(queue.answered(1, true));
    assertTrue(queue.due(), "the later changes are not saved yet");
    queue.sending(2);
    assertTrue(queue.answered(2, true));
    assertFalse(queue.unsaved());
  }

  @Test
  void whoeverWaitsHearsOnlyWhenTheirChangeIsSaved() {
    queue.whenStored(told::add);
    assertEquals(List.of(true), told, "nothing to save");
    queue.changed();
    queue.sending(1);
    queue.changed();
    queue.whenStored(told::add);
    queue.answered(1, true);
    assertEquals(List.of(true), told, "their change was not in that save");
    queue.sending(2);
    queue.answered(2, true);
    assertEquals(List.of(true, true), told);
  }

  @Test
  void aFailedSaveKeepsTheChangesAndTellsOnce() {
    queue.changed();
    queue.whenStored(told::add);
    queue.sending(1);
    assertTrue(queue.answered(1, false));
    assertEquals(List.of(false), told);
    assertTrue(queue.due());
    queue.sending(2);
    queue.answered(2, true);
    assertEquals(List.of(false), told);
  }

  @Test
  void anAnswerToAnotherSaveChangesNothing() {
    queue.changed();
    queue.sending(2);
    assertFalse(queue.answered(1, true));
    assertTrue(queue.unsaved());
    assertFalse(queue.due());
  }
}
