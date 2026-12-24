package com.einsteinmods.notebook.core;

/**
 * Scroll offsets of a view showing part of a longer content, and how a wheel or trackpad turn
 * splits into sideways and up-down amounts.
 */
public final class ScrollRange {
  private ScrollRange() {}

  /** {@code offset} kept between 0 and the content's overflow (0 when it fits the view). */
  public static int clamp(int offset, int contentSize, int viewSize) {
    return Math.clamp(offset, 0, Math.max(0, contentSize - viewSize));
  }

  /**
   * The sideways part of a scroll: the device's own sideways amount; with Shift held on a wheel
   * that has none, its up-down amount instead.
   */
  public static double horizontal(double scrollX, double scrollY, boolean shift) {
    return shift && scrollX == 0 ? scrollY : scrollX;
  }

  /**
   * The up-down part of a scroll: none when Shift turned it sideways ({@link #horizontal}), else
   * the device's own. A trackpad's diagonal swipe keeps both parts.
   */
  public static double vertical(double scrollX, double scrollY, boolean shift) {
    return shift && scrollX == 0 ? 0 : scrollY;
  }
}
