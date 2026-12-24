package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ShareRateLimitTest {
  private static final UUID ALEX = new UUID(0, 1);
  private static final UUID STEVE = new UUID(0, 2);

  private long now = 1_000_000L;

  private ShareRateLimit limit() {
    return ShareRateLimit.standard(() -> now);
  }

  @Test
  void theSixthShareWithinAMinuteIsRefused() {
    ShareRateLimit limit = limit();
    for (int share = 0; share < NotebookLimits.MAX_SHARES_PER_WINDOW; share++) {
      assertTrue(limit.tryAcquire(ALEX), "share " + share);
      now += 1_000;
    }
    assertFalse(limit.tryAcquire(ALEX));
  }

  @Test
  void aSlotFreesAMinuteAfterTheOldestShare() {
    ShareRateLimit limit = limit();
    long first = now;
    for (int share = 0; share < NotebookLimits.MAX_SHARES_PER_WINDOW; share++) {
      assertTrue(limit.tryAcquire(ALEX));
      now += 1_000;
    }
    now = first + NotebookLimits.SHARE_WINDOW_MILLIS - 1;
    assertFalse(limit.tryAcquire(ALEX), "one millisecond early");
    now = first + NotebookLimits.SHARE_WINDOW_MILLIS;
    assertTrue(limit.tryAcquire(ALEX), "the first share left the window");
    assertFalse(limit.tryAcquire(ALEX), "the second one has not yet");
  }

  @Test
  void refusedSharesDoNotTakeASlot() {
    ShareRateLimit limit = new ShareRateLimit(1, 10, () -> now);
    assertTrue(limit.tryAcquire(ALEX));
    now += 9;
    assertFalse(limit.tryAcquire(ALEX));
    now += 1;
    assertTrue(limit.tryAcquire(ALEX), "the refused try at +9 did not restart the window");
  }

  @Test
  void playersAreCountedApart() {
    ShareRateLimit limit = limit();
    for (int share = 0; share < NotebookLimits.MAX_SHARES_PER_WINDOW; share++) {
      assertTrue(limit.tryAcquire(ALEX));
    }
    assertFalse(limit.tryAcquire(ALEX));
    assertTrue(limit.tryAcquire(STEVE));
  }

  @Test
  void recordsAreDroppedOnceTheirSharesLeaveTheWindow() {
    ShareRateLimit limit = limit();
    limit.tryAcquire(ALEX);
    now += NotebookLimits.SHARE_WINDOW_MILLIS - 1;
    limit.tryAcquire(STEVE);
    assertEquals(2, limit.trackedPlayers(), "Alex's share still counts");
    now += 1;
    limit.tryAcquire(new UUID(0, 3));
    assertEquals(2, limit.trackedPlayers(), "Alex's record is gone, Steve's is not");
  }

  @Test
  void refusesAnEmptyLimit() {
    assertThrows(IllegalArgumentException.class, () -> new ShareRateLimit(0, 10, () -> now));
    assertThrows(IllegalArgumentException.class, () -> new ShareRateLimit(1, 0, () -> now));
  }
}
