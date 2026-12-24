package com.einsteinmods.notebook.core;

import org.jspecify.annotations.Nullable;

/**
 * The size a JPEG says it has, read from its headers without decoding it. Pictures of a shared
 * album come from other players: both the server and whoever shows one check it with {@link
 * #readable} first, so a small file never opens as a huge picture.
 */
public record JpegSize(int width, int height) {
  private static final int BYTE = 0xFF;
  private static final int START_OF_IMAGE = 0xD8;
  private static final int START_OF_SCAN = 0xDA;
  private static final int END_OF_IMAGE = 0xD9;
  private static final int BASELINE = 0xC0;
  private static final int PROGRESSIVE = 0xC2;
  private static final int LENGTH_BYTES = 2;

  /** After a frame's marker: its length, the bits per colour, its height and its width. */
  private static final int FRAME_HEIGHT_AT = 3;

  private static final int FRAME_WIDTH_AT = 5;
  private static final int FRAME_BYTES = 7;

  /** Whether these are a picture an album takes: a JPEG, not too heavy nor too big. */
  public static boolean readable(byte[] bytes) {
    if (bytes.length > NotebookLimits.MAX_PHOTO_BYTES) {
      return false;
    }
    JpegSize size = of(bytes);
    return size != null
        && size.width >= 1
        && size.height >= 1
        && size.width <= NotebookLimits.MAX_PHOTO_SIDE
        && size.height <= NotebookLimits.MAX_PHOTO_SIDE;
  }

  /** The size, or null when the bytes do not start as a JPEG with one. */
  static @Nullable JpegSize of(byte[] bytes) {
    if (bytes.length < LENGTH_BYTES || at(bytes, 0) != BYTE || at(bytes, 1) != START_OF_IMAGE) {
      return null;
    }
    int marker = LENGTH_BYTES;
    while (marker + LENGTH_BYTES + FRAME_BYTES <= bytes.length && at(bytes, marker) == BYTE) {
      int kind = at(bytes, marker + 1);
      int segment = marker + LENGTH_BYTES;
      if (kind == START_OF_SCAN || kind == END_OF_IMAGE) {
        return null;
      }
      if (kind >= BASELINE && kind <= PROGRESSIVE) {
        return new JpegSize(
            pair(bytes, segment + FRAME_WIDTH_AT), pair(bytes, segment + FRAME_HEIGHT_AT));
      }
      int length = pair(bytes, segment);
      if (length < LENGTH_BYTES) {
        return null;
      }
      marker = segment + length;
    }
    return null;
  }

  private static int at(byte[] bytes, int index) {
    return bytes[index] & BYTE;
  }

  private static int pair(byte[] bytes, int index) {
    return at(bytes, index) << Byte.SIZE | at(bytes, index + 1);
  }
}
