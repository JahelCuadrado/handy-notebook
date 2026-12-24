package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Shares received and not yet forgotten, in memory only: each gets a number (shown in its chat
 * line's "Add to my notebook" command) and nothing reaches the notebook until the player accepts
 * it. Only the last {@link #MAX_PENDING} are kept (the oldest is dropped), and {@link #clear} (on
 * disconnect) forgets them all. Numbers are never reused, so an old chat line can never accept a
 * newer share.
 */
public final class PendingShares {
  /** Shares kept at once. */
  public static final int MAX_PENDING = 20;

  /** A received share: its number, who sent it, what it is, and whether it was added already. */
  public record Pending(int number, String sender, SharedContent content, boolean accepted) {}

  private final List<Pending> pending = new ArrayList<>(MAX_PENDING);
  private int nextNumber = 1;

  /**
   * Keeps a received share, dropping the oldest when {@link #MAX_PENDING} are kept already.
   *
   * @return its number
   */
  public int add(String sender, SharedContent content) {
    if (pending.size() == MAX_PENDING) {
      pending.removeFirst();
    }
    int number = nextNumber++;
    pending.add(new Pending(number, sender, content, false));
    return number;
  }

  /** The share numbered {@code number}, or null when it was never received or is forgotten. */
  public @Nullable Pending get(int number) {
    for (Pending each : pending) {
      if (each.number() == number) {
        return each;
      }
    }
    return null;
  }

  /** Marks share {@code number} as added, so accepting it again adds nothing. */
  public void markAccepted(int number) {
    for (int index = 0; index < pending.size(); index++) {
      Pending each = pending.get(index);
      if (each.number() == number) {
        pending.set(index, new Pending(number, each.sender(), each.content(), true));
        return;
      }
    }
  }

  /** Forgets every share (disconnect): what was not accepted is gone. */
  public void clear() {
    pending.clear();
  }

  public int size() {
    return pending.size();
  }
}
