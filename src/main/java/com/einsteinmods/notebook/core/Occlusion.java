package com.einsteinmods.notebook.core;

import java.util.Arrays;

/**
 * Which parts of overlapping, equally sized rectangles stay in sight when they are drawn in order,
 * each later one on top (the corkboard's notes). Pure and computed when the notes change, so a
 * frame can skip what nothing would show.
 *
 * <p>Each rectangle's uncovered area is kept as a few pieces, cut by every later rectangle that
 * overlaps it. Past {@link #MAX_PIECES} pieces the cutting stops and the pieces left count as
 * uncovered: the answer may then show more than needed, never less.
 */
public final class Occlusion {
  /** Most pieces kept per rectangle before giving up on cutting it further. */
  public static final int MAX_PIECES = 64;

  private static final int CORNERS = 4;
  private static final int[] NOTHING = new int[0];

  private Occlusion() {}

  /**
   * @param x each rectangle's left edge
   * @param y each rectangle's top edge, in the same order (drawing order: later on top)
   * @param skip a rectangle to leave out as if it were not there (one being dragged), or -1
   * @return per rectangle, its uncovered pieces as {@code x0, y0, x1, y1} quadruples (right and
   *     bottom exclusive); empty when later rectangles cover it whole
   */
  public static int[][] uncovered(int[] x, int[] y, int width, int height, int skip) {
    int count = x.length;
    int[][] result = new int[count][];
    int[] pieces = new int[MAX_PIECES * CORNERS];
    int[] next = new int[MAX_PIECES * CORNERS];
    for (int index = 0; index < count; index++) {
      pieces[0] = x[index];
      pieces[1] = y[index];
      pieces[2] = x[index] + width;
      pieces[3] = y[index] + height;
      int pieceCount = 1;
      for (int later = index + 1; later < count && pieceCount > 0; later++) {
        if (later == skip
            || Math.abs(x[later] - x[index]) >= width
            || Math.abs(y[later] - y[index]) >= height) {
          continue;
        }
        int cut =
            cut(pieces, pieceCount, next, x[later], y[later], x[later] + width, y[later] + height);
        if (cut < 0) {
          break; // Too many pieces: keep the current ones (shows at least what is in sight).
        }
        int[] swap = pieces;
        pieces = next;
        next = swap;
        pieceCount = cut;
      }
      result[index] =
          index == skip
              ? NOTHING
              : pieceCount == 0 ? NOTHING : Arrays.copyOf(pieces, pieceCount * CORNERS);
    }
    return result;
  }

  /**
   * Writes into {@code out} the parts of each piece outside the cutting rectangle.
   *
   * @return how many pieces were written, or -1 when they would be more than {@link #MAX_PIECES}
   */
  private static int cut(
      int[] pieces, int count, int[] out, int cutX0, int cutY0, int cutX1, int cutY1) {
    int written = 0;
    for (int piece = 0; piece < count; piece++) {
      int base = piece * CORNERS;
      int x0 = pieces[base];
      int y0 = pieces[base + 1];
      int x1 = pieces[base + 2];
      int y1 = pieces[base + 3];
      if (cutX0 >= x1 || cutX1 <= x0 || cutY0 >= y1 || cutY1 <= y0) {
        written = put(out, written, x0, y0, x1, y1);
      } else {
        // Up to four parts: the band above, the band below, then left and right between them.
        int top = Math.max(y0, cutY0);
        int bottom = Math.min(y1, cutY1);
        if (cutY0 > y0) {
          written = put(out, written, x0, y0, x1, top);
        }
        if (cutY1 < y1) {
          written = put(out, written, x0, bottom, x1, y1);
        }
        if (cutX0 > x0) {
          written = put(out, written, x0, top, cutX0, bottom);
        }
        if (cutX1 < x1) {
          written = put(out, written, cutX1, top, x1, bottom);
        }
      }
      if (written < 0) {
        return -1;
      }
    }
    return written;
  }

  private static int put(int[] out, int written, int x0, int y0, int x1, int y1) {
    if (written < 0 || written == MAX_PIECES) {
      return -1;
    }
    int base = written * CORNERS;
    out[base] = x0;
    out[base + 1] = y0;
    out[base + 2] = x1;
    out[base + 3] = y1;
    return written + 1;
  }

  /** Whether the rectangle from {@code x0, y0} to {@code x1, y1} touches any of the pieces. */
  public static boolean intersects(int[] pieces, int x0, int y0, int x1, int y1) {
    for (int base = 0; base < pieces.length; base += CORNERS) {
      if (x0 < pieces[base + 2]
          && x1 > pieces[base]
          && y0 < pieces[base + 3]
          && y1 > pieces[base + 1]) {
        return true;
      }
    }
    return false;
  }
}
