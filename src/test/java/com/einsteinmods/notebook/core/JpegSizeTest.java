package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

public class JpegSizeTest {
  /** The headers of a JPEG of this size (up to 65535 a side), without its pixels. */
  public static byte[] jpeg(int width, int height) {
    return new byte[] {
      (byte) 0xFF,
      (byte) 0xD8, // Start.
      (byte) 0xFF,
      (byte) 0xE0,
      0,
      4,
      1,
      1, // A segment to skip.
      (byte) 0xFF,
      (byte) 0xC0,
      0,
      17,
      8, // A baseline frame.
      (byte) (height >> 8),
      (byte) height,
      (byte) (width >> 8),
      (byte) width,
      3
    };
  }

  @Test
  void readsTheSizeOfARealOne() throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(300, 170, BufferedImage.TYPE_INT_RGB), "jpg", out);
    assertEquals(new JpegSize(300, 170), JpegSize.of(out.toByteArray()));
    assertTrue(JpegSize.readable(out.toByteArray()));
  }

  @Test
  void refusesWhatIsTooBigEmptyOrNotOne() {
    assertTrue(JpegSize.readable(jpeg(1280, 1280)));
    assertFalse(JpegSize.readable(jpeg(1281, 10)));
    assertFalse(JpegSize.readable(jpeg(10, 65_535)));
    assertFalse(JpegSize.readable(jpeg(0, 10)));
    assertFalse(JpegSize.readable(Arrays.copyOf(jpeg(10, 10), NotebookLimits.MAX_PHOTO_BYTES + 1)));
    assertNull(JpegSize.of(new byte[0]));
    assertNull(JpegSize.of(new byte[100]));
  }

  @Test
  void neverReadsPastTheEnd() {
    byte[] whole = jpeg(10, 10);
    for (int length = 0; length < whole.length - 1; length++) {
      assertNull(JpegSize.of(Arrays.copyOf(whole, length)), "cut at " + length);
    }
    byte[] stuck = jpeg(10, 10);
    stuck[5] = 0; // A segment of no length.
    assertNull(JpegSize.of(stuck));
  }
}
