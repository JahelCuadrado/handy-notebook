package com.einsteinmods.notebook.core;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One line of a card's checklist: a short text ({@link NotebookLimits#subtask}), a tick and, on a
 * live board, who is to do it (null for nobody in particular).
 */
public record Subtask(String text, boolean done, @Nullable UUID person) {
  public Subtask {
    text = NotebookLimits.subtask(text);
  }

  /** A subtask of nobody in particular. */
  public Subtask(String text, boolean done) {
    this(text, done, null);
  }
}
