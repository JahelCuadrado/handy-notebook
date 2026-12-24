package com.einsteinmods.notebook.core;

/**
 * A point that slides to each new place in the time between two messages, instead of jumping.
 * Asking where it is allocates nothing.
 */
public final class Glide {
  private final int millis;
  private double fromX;
  private double fromY;
  private double toX;
  private double toY;
  private long start;

  /**
   * @param millis how long it takes to a new place
   */
  public Glide(int millis) {
    this.millis = millis;
  }

  /** Puts it somewhere at once. */
  public void place(double x, double y) {
    fromX = x;
    fromY = y;
    toX = x;
    toY = y;
  }

  /** Slides from where it is now. */
  public void moveTo(double x, double y, long now) {
    double nowX = x(now);
    double nowY = y(now);
    fromX = nowX;
    fromY = nowY;
    toX = x;
    toY = y;
    start = now;
  }

  /** Moves everything down: what it is measured from has changed, not where it is. */
  public void shiftY(double by) {
    fromY += by;
    toY += by;
  }

  public double x(long now) {
    return fromX + (toX - fromX) * done(now);
  }

  public double y(long now) {
    return fromY + (toY - fromY) * done(now);
  }

  private double done(long now) {
    return Math.clamp((double) (now - start) / millis, 0.0, 1.0);
  }
}
