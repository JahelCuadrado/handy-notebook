package com.einsteinmods.notebook.core;

/**
 * What the others looking at a live board know of this player's mouse, and so when they must be
 * told: only while somebody looks, {@link #MILLIS} apart at least while it moves, and at once when
 * it leaves the board. Nothing is allocated.
 */
public final class ToldPointer {
  /** The least time between two messages about a mouse that moves. */
  public static final int MILLIS = 100;

  private Pointer told = Pointer.AWAY;
  private boolean watched;

  /** Whether someone began to look after the last message: only the others know {@link #told}. */
  private boolean newcomer;

  private long askedAt;

  /** Another board is looked at, or none. */
  public void clear() {
    told = Pointer.AWAY;
    watched = false;
    newcomer = false;
  }

  /** Whether anyone else is looking: nobody else needs this player's mouse. */
  public void watched(boolean now) {
    watched = now;
  }

  /** Someone began to look: they think the mouse is away. */
  public void joined() {
    newcomer = true;
  }

  /** Whether it is time to work out where the mouse is. Asked every frame. */
  public boolean due(long now) {
    return watched && now - askedAt >= MILLIS;
  }

  /** The mouse is there now; returns whether the others must be told. */
  public boolean moved(Pointer pointer, long now) {
    askedAt = now;
    boolean tell = !pointer.equals(told) || (newcomer && !pointer.away());
    told = pointer;
    newcomer = false;
    return tell;
  }

  /** The mouse left the board; returns whether the others must be told. */
  public boolean left() {
    boolean tell = watched && !told.away();
    told = Pointer.AWAY;
    newcomer = false;
    return tell;
  }

  /** Where the others were last told the mouse is. */
  public Pointer told() {
    return told;
  }
}
