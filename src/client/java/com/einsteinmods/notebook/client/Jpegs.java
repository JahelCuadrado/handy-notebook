package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.JpegSize;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.PhotoFiles;
import com.einsteinmods.notebook.core.PhotoFit;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImage;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Pictures of shared albums as JPEG, with the library vanilla reads and writes its PNGs with
 * ({@code NativeImage}, which takes nothing else). A 1080p screenshot goes from 1.4 MB to 134 KB on
 * average. Slow (about 14 ms to write, 4 to read, besides reading the PNG): worker threads only.
 */
final class Jpegs {
  private static final int COLOURS = 4;

  /** Tried in order until the picture is light enough. */
  private static final int[] QUALITIES = {85, 70, 50, 30};

  private Jpegs() {}

  /** A screenshot made small enough for an album. */
  static byte[] fromScreenshot(Path file) throws IOException {
    if (!PhotoFiles.readable(file)) {
      throw new IOException("not a screenshot: " + file);
    }
    int side = NotebookLimits.MAX_PHOTO_SIDE;
    try (InputStream in = Files.newInputStream(file);
        NativeImage full = NativeImage.read(in)) {
      PhotoFit fit = PhotoFit.inside(full.getWidth(), full.getHeight(), side, side);
      try (NativeImage small = new NativeImage(fit.shownWidth(), fit.shownHeight(), false)) {
        full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
        for (int quality : QUALITIES) {
          byte[] jpeg = write(small, quality);
          if (jpeg.length <= NotebookLimits.MAX_PHOTO_BYTES) {
            return jpeg;
          }
        }
      }
    }
    throw new IOException("too much detail for an album: " + file);
  }

  private static byte[] write(NativeImage image, int quality) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (STBIWriteCallback callback =
        STBIWriteCallback.create(
            (context, data, size) -> {
              byte[] part = new byte[size];
              STBIWriteCallback.getData(data, size).get(part);
              out.write(part, 0, size);
            })) {
      int written =
          STBImageWrite.stbi_write_jpg_to_func(
              callback,
              MemoryUtil.NULL,
              image.getWidth(),
              image.getHeight(),
              COLOURS,
              image.getPixelBytes(),
              quality);
      if (written == 0) {
        throw new IOException("could not write a JPEG");
      }
    }
    return out.toByteArray();
  }

  /** A picture that came from another player: its size is checked before it is decoded. */
  static NativeImage read(byte[] jpeg) throws IOException {
    if (!JpegSize.readable(jpeg)) {
      throw new IOException("not a picture of an album");
    }
    ByteBuffer bytes = MemoryUtil.memAlloc(jpeg.length);
    try (MemoryStack stack = MemoryStack.stackPush()) {
      bytes.put(jpeg).flip();
      IntBuffer width = stack.mallocInt(1);
      IntBuffer height = stack.mallocInt(1);
      ByteBuffer pixels =
          STBImage.stbi_load_from_memory(bytes, width, height, stack.mallocInt(1), COLOURS);
      if (pixels == null) {
        throw new IOException("could not read a JPEG: " + STBImage.stbi_failure_reason());
      }
      try {
        // Copied, so that the image frees memory it asked for itself (it keeps count of it).
        NativeImage image = new NativeImage(width.get(0), height.get(0), false);
        MemoryUtil.memCopy(pixels, image.getPixelBytes());
        return image;
      } finally {
        STBImage.stbi_image_free(pixels);
      }
    } finally {
      MemoryUtil.memFree(bytes);
    }
  }
}
