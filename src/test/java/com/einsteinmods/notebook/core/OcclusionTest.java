package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class OcclusionTest {
  private static final int SIZE = 10;
  private static final long SEED = 26_3L;
  private static final int LAYOUTS = 200;
  private static final int MAX_NOTES = 12;
  private static final int SPREAD = 20;

  @Test
  void aNoteRightOnTopHidesTheOneBelow() {
    int[][] pieces = Occlusion.uncovered(new int[] {5, 5}, new int[] {5, 5}, SIZE, SIZE, -1);
    assertEquals(0, pieces[0].length);
    assertArrayEquals(new int[] {5, 5, 15, 15}, pieces[1]);
  }

  @Test
  void aShiftedNoteLeavesAStripInSight() {
    int[][] pieces = Occlusion.uncovered(new int[] {0, 3}, new int[] {0, 0}, SIZE, SIZE, -1);
    assertArrayEquals(new int[] {0, 0, 3, 10}, pieces[0]);
    assertTrue(Occlusion.intersects(pieces[0], 1, 2, 8, 4));
    assertFalse(Occlusion.intersects(pieces[0], 4, 2, 8, 4));
  }

  @Test
  void severalNotesTogetherCoverOne() {
    // Four notes around the corners of the first cover it whole; none alone does.
    int[][] pieces =
        Occlusion.uncovered(
            new int[] {5, 0, 10, 0, 10}, new int[] {5, 0, 0, 10, 10}, SIZE, SIZE, -1);
    assertEquals(0, pieces[0].length);
  }

  @Test
  void farNotesCoverNothingAndASkippedNoteHidesNothing() {
    int[][] apart = Occlusion.uncovered(new int[] {0, 50}, new int[] {0, 50}, SIZE, SIZE, -1);
    assertArrayEquals(new int[] {0, 0, 10, 10}, apart[0]);
    int[][] skipped = Occlusion.uncovered(new int[] {5, 5}, new int[] {5, 5}, SIZE, SIZE, 1);
    assertArrayEquals(new int[] {5, 5, 15, 15}, skipped[0]);
    assertEquals(0, skipped[1].length);
  }

  /** Every pixel of every note: shown exactly when no later note covers it (seeded piles). */
  @Test
  void matchesAPixelByPixelCheck() {
    Random random = new Random(SEED);
    for (int layout = 0; layout < LAYOUTS; layout++) {
      int count = 2 + random.nextInt(MAX_NOTES);
      int[] x = new int[count];
      int[] y = new int[count];
      for (int index = 0; index < count; index++) {
        x[index] = random.nextInt(SPREAD);
        y[index] = random.nextInt(SPREAD);
      }
      int[][] pieces = Occlusion.uncovered(x, y, SIZE, SIZE, -1);
      for (int index = 0; index < count; index++) {
        for (int px = x[index]; px < x[index] + SIZE; px++) {
          for (int py = y[index]; py < y[index] + SIZE; py++) {
            boolean covered = false;
            for (int later = index + 1; later < count && !covered; later++) {
              covered =
                  px >= x[later] && px < x[later] + SIZE && py >= y[later] && py < y[later] + SIZE;
            }
            assertEquals(
                !covered,
                Occlusion.intersects(pieces[index], px, py, px + 1, py + 1),
                "layout " + layout + ", note " + index + ", pixel " + px + "," + py);
          }
        }
      }
    }
  }

  /** Past the piece limit a note counts as more in sight than it is, never less. */
  @Test
  void tooManyPiecesNeverHideWhatIsInSight() {
    int count = Occlusion.MAX_PIECES * 4;
    int[] x = new int[count];
    int[] y = new int[count];
    // Later notes sit in a staircase over the first one's top-left, each a pixel further.
    for (int index = 1; index < count; index++) {
      x[index] = index % SIZE - SIZE + 1 + index / SIZE % 2;
      y[index] = index / SIZE % SIZE - SIZE + 1;
    }
    int[][] pieces = Occlusion.uncovered(x, y, SIZE, SIZE, -1);
    for (int px = 0; px < SIZE; px++) {
      for (int py = 0; py < SIZE; py++) {
        boolean covered = false;
        for (int later = 1; later < count && !covered; later++) {
          covered =
              px >= x[later] && px < x[later] + SIZE && py >= y[later] && py < y[later] + SIZE;
        }
        if (!covered) {
          assertTrue(Occlusion.intersects(pieces[0], px, py, px + 1, py + 1), px + "," + py);
        }
      }
    }
  }
}
