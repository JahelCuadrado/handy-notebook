package com.einsteinmods.notebook.core;

/**
 * Where a section's buttons go, each as wide as its text needs: on the right of the top bar, beside
 * the title, and the ones that do not fit on more rows under it. Rows are filled in order and
 * aligned to the right. Worked out when the screen is laid out, never per frame.
 *
 * @param x each button's left edge
 * @param width each button's width: as asked, or the whole row for one wider than that
 * @param row each button's row, 0 for the title's
 * @param rows how many rows there are, at least 1
 */
public record ButtonFlow(int[] x, int[] width, int[] row, int rows) {
  /**
   * @param widths what each button needs
   * @param titleRoom what the title keeps of the first row
   */
  public static ButtonFlow of(int[] widths, int left, int right, int gap, int titleRoom) {
    int count = widths.length;
    int[] x = new int[count];
    int[] width = new int[count];
    int[] row = new int[count];
    int next = 0;
    int rows = 0;
    while (next < count || rows == 0) {
      int room = right - left - (rows == 0 ? titleRoom : 0);
      int end = next;
      int used = 0;
      while (end < count) {
        int wanted = rows == 0 ? widths[end] : Math.min(widths[end], room);
        int more = wanted + (end == next ? 0 : gap);
        if (used + more > room) {
          break;
        }
        width[end] = wanted;
        used += more;
        end++;
      }
      int at = right - used;
      for (int index = next; index < end; index++) {
        x[index] = at;
        row[index] = rows;
        at += width[index] + gap;
      }
      next = end;
      rows++;
    }
    return new ButtonFlow(x, width, row, rows);
  }

  /**
   * The widths of buttons side by side that fill {@code room} to the last pixel: all the same (the
   * first ones 1 px more when it does not divide), or, when a text does not fit so, what each text
   * needs and an equal part of what is left.
   */
  public static int[] across(int[] needed, int room, int gap) {
    int count = needed.length;
    int free = room - gap * (count - 1);
    int[] widths = new int[count];
    boolean even = true;
    int least = 0;
    for (int index = 0; index < count; index++) {
      widths[index] = part(free, count, index);
      even &= needed[index] <= widths[index];
      least += needed[index];
    }
    if (!even) {
      for (int index = 0; index < count; index++) {
        widths[index] = needed[index] + part(free - least, count, index);
      }
    }
    for (int index = 0; index < count; index++) {
      widths[index] = Math.max(1, widths[index]);
    }
    return widths;
  }

  private static int part(int total, int count, int index) {
    return Math.floorDiv(total, count) + (index < Math.floorMod(total, count) ? 1 : 0);
  }
}
