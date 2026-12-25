package com.einsteinmods.notebook.core;

/** How the paper of something pinned to the game screen is drawn. */
public enum PinPaper {
  /** As {@link Settings#pinsClear} says, also when the player changes it later. */
  DEFAULT,
  SOLID,
  CLEAR;

  /** Whether the world shows through it, given what the settings say. */
  public boolean clear(boolean byDefault) {
    return this == DEFAULT ? byDefault : this == CLEAR;
  }

  /** The other way round; what the settings already say is not kept as a choice of its own. */
  public PinPaper flipped(boolean byDefault) {
    boolean next = !clear(byDefault);
    return next == byDefault ? DEFAULT : next ? CLEAR : SOLID;
  }
}
