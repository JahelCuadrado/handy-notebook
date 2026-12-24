package com.einsteinmods.notebook.core;

import java.util.List;

/** A column of a live board: its id, its name and its cards, top to bottom. */
public record LiveColumn(String id, String title, List<LiveCard> cards) {
  public LiveColumn {
    title = NotebookLimits.title(title);
    cards = List.copyOf(cards);
  }
}
