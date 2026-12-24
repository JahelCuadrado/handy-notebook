package com.einsteinmods.notebook.core;

/**
 * A part of a picture and the size it is shown at.
 *
 * @param x left of the part
 * @param y top of the part
 * @param width of the part
 * @param height of the part
 * @param shownWidth at least 1
 * @param shownHeight at least 1
 */
public record PhotoFit(int x, int y, int width, int height, int shownWidth, int shownHeight) {
  /** The whole picture as big as a frame allows, never bigger than it is. */
  public static PhotoFit inside(int width, int height, int frameWidth, int frameHeight) {
    double scale =
        Math.min(1, Math.min((double) frameWidth / width, (double) frameHeight / height));
    return new PhotoFit(
        0, 0, width, height, scaled(width, scale, frameWidth), scaled(height, scale, frameHeight));
  }

  /** The middle of the picture with the frame's shape, filling the frame. */
  public static PhotoFit filling(int width, int height, int frameWidth, int frameHeight) {
    int partWidth = width;
    int partHeight = height;
    if ((long) width * frameHeight > (long) height * frameWidth) {
      partWidth = Math.max(1, (int) ((long) height * frameWidth / frameHeight));
    } else {
      partHeight = Math.max(1, (int) ((long) width * frameHeight / frameWidth));
    }
    return new PhotoFit(
        (width - partWidth) / 2,
        (height - partHeight) / 2,
        partWidth,
        partHeight,
        frameWidth,
        frameHeight);
  }

  private static int scaled(int size, double scale, int frame) {
    return Math.clamp(Math.round(size * scale), 1, Math.max(1, frame));
  }
}
