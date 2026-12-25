package com.einsteinmods.notebook.core;

/**
 * Something that has a {@link Pin}: a card or a sticky note, this very object of the notebook, or
 * something found by its id.
 */
public sealed interface Pinned {
  Pin pin();

  record OfCard(Card card, Pin pin) implements Pinned {}

  record OfNote(StickyNote note, Pin pin) implements Pinned {}

  record OfItem(ItemRef ref, Pin pin) implements Pinned {}
}
