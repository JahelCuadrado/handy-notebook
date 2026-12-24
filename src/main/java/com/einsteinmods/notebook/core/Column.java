package com.einsteinmods.notebook.core;

import java.util.List;

/** A named column of a board, holding its cards top to bottom. */
public record Column(String title, List<Card> cards) {
  public Column {
    title = NotebookLimits.title(title);
    cards = List.copyOf(cards);
  }

  public static Column named(String title) {
    return new Column(title, List.of());
  }
}
