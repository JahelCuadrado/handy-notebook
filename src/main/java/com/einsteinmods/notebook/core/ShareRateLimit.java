package com.einsteinmods.notebook.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * How many shares each player may send: at most {@code maxShares} in any {@code windowMillis}
 * (sliding window). Only shares let through count; a refused one does not take a slot. Each player
 * keeps a ring of the times of their last {@code maxShares} shares. Leaving does not drop it
 * (reconnecting would restart the count); the records whose shares all left the window are dropped
 * when a player without one shares, so the map holds little more than who shared in the last
 * window.
 *
 * <p>Not thread-safe: the server calls it on its own thread only. Cost: one map lookup and one
 * array read per share, a walk over the records when a player without one shares; nothing between
 * shares.
 */
public final class ShareRateLimit {
  private final int maxShares;
  private final long windowMillis;
  private final LongSupplier clock;
  private final Map<UUID, Ring> players = new HashMap<>();

  /** The times of a player's last shares, oldest at {@link #next} once the ring is full. */
  private static final class Ring {
    private final long[] times;
    private int count;
    private int next;
    private long last;

    private Ring(int size) {
      times = new long[size];
    }
  }

  /**
   * @param clock the current time in milliseconds (injected so tests control it; {@code
   *     System::currentTimeMillis} or a monotonic clock in the game)
   */
  public ShareRateLimit(int maxShares, long windowMillis, LongSupplier clock) {
    if (maxShares < 1 || windowMillis < 1) {
      throw new IllegalArgumentException("a share limit needs at least one share and 1 ms");
    }
    this.maxShares = maxShares;
    this.windowMillis = windowMillis;
    this.clock = clock;
  }

  /**
   * {@link NotebookLimits#MAX_SHARES_PER_WINDOW} per {@link NotebookLimits#SHARE_WINDOW_MILLIS}.
   */
  public static ShareRateLimit standard(LongSupplier clock) {
    return new ShareRateLimit(
        NotebookLimits.MAX_SHARES_PER_WINDOW, NotebookLimits.SHARE_WINDOW_MILLIS, clock);
  }

  /**
   * Whether {@code player} may share now; if so, the share is counted.
   *
   * @return false when the player already shared {@code maxShares} times within the window
   */
  public boolean tryAcquire(UUID player) {
    long now = clock.getAsLong();
    Ring ring = players.get(player);
    if (ring == null) {
      players.values().removeIf(other -> now - other.last >= windowMillis);
      ring = new Ring(maxShares);
      players.put(player, ring);
    }
    if (ring.count == maxShares && now - ring.times[ring.next] < windowMillis) {
      return false;
    }
    ring.times[ring.next] = now;
    ring.last = now;
    ring.next = (ring.next + 1) % maxShares;
    ring.count = Math.min(ring.count + 1, maxShares);
    return true;
  }

  /** How many players have a record (for tests). */
  public int trackedPlayers() {
    return players.size();
  }
}
