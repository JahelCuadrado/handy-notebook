package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.PhotoFiles;
import com.einsteinmods.notebook.core.PhotoFiles.Photo;
import com.einsteinmods.notebook.core.PhotoFit;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The game folder's screenshots, only read, and the pictures shown on the graphics card: theirs and
 * those of shared albums, asked of the server ({@link AlbumClient#fetch}).
 *
 * <p>Cost: nothing while the notebook is closed ({@link #release}). The folder is listed and the
 * pictures are read, decoded and shrunk on vanilla's worker threads, {@value #MAX_LOADING} at a
 * time, and only those drawn; the render thread only uploads the small copy. Copies have the size
 * they are drawn at, and the ones not drawn lately go once all take {@link #MAX_BYTES}. The picture
 * open on its own is one more, no bigger than the window. All but the loading is on the render
 * thread.
 */
final class Photos {
  private static final int MAX_LOADING = 2;
  private static final long MAX_BYTES = 32L * 1024 * 1024;
  private static final int BYTES_PER_PIXEL = 4;

  /** A picture: asked for, there, or impossible to read. */
  private static final class Copy {
    private @Nullable TextureResources texture;
    private boolean failed;
    private long bytes;
    private long drawn;
  }

  /** Which part of a picture of some size to keep, and at which size. */
  private interface Shape {
    PhotoFit of(int width, int height);
  }

  private List<Photo> list = List.of();
  private boolean listed;
  private int version;

  private final AlbumClient albums;
  private final Map<Picture, Copy> copies = new HashMap<>();
  private int copyWidth;
  private int copyHeight;
  private long bytes;
  private long frame;
  private int loading;

  /** Goes up when what is being loaded is no longer wanted. */
  private int round;

  private @Nullable Copy open;

  Photos(AlbumClient albums) {
    this.albums = albums;
  }

  static Path folder(Minecraft minecraft) {
    return minecraft.gameDirectory.toPath().resolve("screenshots");
  }

  /** The screenshots, newest first, as last listed. */
  List<Photo> list() {
    return list;
  }

  /** Whether the folder has been listed since the notebook was opened. */
  boolean listed() {
    return listed;
  }

  /** Changes when {@link #list} does. */
  int version() {
    return version;
  }

  /** Lists the folder again, in the background. */
  void look(Minecraft minecraft) {
    Path folder = folder(minecraft);
    int asked = round;
    Util.ioPool()
        .execute(
            () -> {
              List<Photo> found = listOrNone(folder);
              minecraft.execute(
                  () -> {
                    if (asked == round && !(listed && found.equals(list))) {
                      list = found;
                      listed = true;
                      version++;
                    }
                  });
            });
  }

  private static List<Photo> listOrNone(Path folder) {
    try {
      return PhotoFiles.list(folder);
    } catch (IOException | RuntimeException unreadable) {
      return List.of();
    }
  }

  /** The size in window pixels of the copies {@link #copy} gives: the others are dropped. */
  void sized(int width, int height) {
    if (width != copyWidth || height != copyHeight) {
      dropCopies();
      copyWidth = width;
      copyHeight = height;
    }
  }

  /** Once per frame, before the {@link #copy}s of that frame. */
  void nextFrame() {
    frame++;
  }

  /**
   * A small copy to draw in this frame, or null while it loads or when it cannot be read. Allocates
   * only when it starts loading one.
   */
  @Nullable TextureResources copy(Minecraft minecraft, Picture photo) {
    Copy copy = copies.get(photo);
    if (copy != null) {
      copy.drawn = frame;
      return copy.texture;
    }
    if (loading < MAX_LOADING) {
      Copy started = new Copy();
      started.drawn = frame;
      copies.put(photo, started);
      int width = copyWidth;
      int height = copyHeight;
      loading++;
      load(
          minecraft,
          photo,
          (fullWidth, fullHeight) -> PhotoFit.filling(fullWidth, fullHeight, width, height),
          image -> {
            loading--;
            keep(photo, started, image);
          });
    }
    return null;
  }

  /** Whether a copy was tried and cannot be read. */
  boolean failed(Picture photo) {
    Copy copy = copies.get(photo);
    return copy != null && copy.failed;
  }

  private void keep(Picture photo, Copy copy, @Nullable NativeImage image) {
    if (copies.get(photo) != copy) {
      close(image);
      return;
    }
    fill(copy, image);
    bytes += copy.bytes;
    while (bytes > MAX_BYTES && dropOldest()) {
      // Until they fit, or all that are left are on screen.
    }
  }

  private static void fill(Copy copy, @Nullable NativeImage image) {
    if (image == null) {
      copy.failed = true;
      return;
    }
    copy.bytes = (long) image.getWidth() * image.getHeight() * BYTES_PER_PIXEL;
    copy.texture = TextureResources.from2dImage(() -> "Notebook photo", image);
    // It is on the graphics card now. The texture closes it again, which does nothing.
    image.close();
  }

  private boolean dropOldest() {
    Picture oldest = null;
    long drawn = frame;
    for (Map.Entry<Picture, Copy> each : copies.entrySet()) {
      if (each.getValue().texture != null && each.getValue().drawn < drawn) {
        oldest = each.getKey();
        drawn = each.getValue().drawn;
      }
    }
    if (oldest == null) {
      return false;
    }
    Copy dropped = copies.remove(oldest);
    bytes -= dropped.bytes;
    close(dropped);
    return true;
  }

  /** Opens one picture whole, in place of the one open, at most this many window pixels big. */
  void open(Minecraft minecraft, Picture photo, int maxWidth, int maxHeight) {
    closeOpen();
    Copy opened = new Copy();
    open = opened;
    load(
        minecraft,
        photo,
        (width, height) -> PhotoFit.inside(width, height, maxWidth, maxHeight),
        image -> {
          if (open == opened) {
            fill(opened, image);
          } else {
            close(image);
          }
        });
  }

  /** The picture open, or null while it loads or when it cannot be read. */
  @Nullable TextureResources opened() {
    Copy now = open;
    return now == null ? null : now.texture;
  }

  /** Whether the picture open cannot be read. */
  boolean openFailed() {
    Copy now = open;
    return now != null && now.failed;
  }

  void closeOpen() {
    Copy closed = open;
    open = null;
    if (closed != null) {
      close(closed);
    }
  }

  /** Forgets everything: the notebook was closed. */
  void release() {
    round++;
    dropCopies();
    closeOpen();
    albums.forgetAsked();
    list = List.of();
    listed = false;
    version++;
  }

  private void dropCopies() {
    List<Copy> dropped = new ArrayList<>(copies.values());
    copies.clear();
    bytes = 0;
    dropped.forEach(Photos::close);
  }

  private static void close(Copy copy) {
    TextureResources texture = copy.texture;
    copy.texture = null;
    if (texture != null) {
      texture.close();
    }
  }

  private static void close(@Nullable NativeImage image) {
    if (image != null) {
      image.close();
    }
  }

  /** Where a picture's pixels come from. */
  private interface Source {
    NativeImage read() throws IOException;
  }

  /**
   * Reads a picture on a worker thread and hands its smaller copy (null when it cannot be read) to
   * {@code then} on the render thread, which has to close it.
   */
  private void load(
      Minecraft minecraft, Picture photo, Shape shape, Consumer<@Nullable NativeImage> then) {
    switch (photo) {
      case Picture.Own(Photo own) -> decode(minecraft, () -> read(own.file()), shape, then);
      case Picture.Shared(String album, LivePhoto shared) ->
          albums.fetch(
              album,
              shared.id(),
              jpeg -> {
                if (jpeg.length == 0) {
                  then.accept(null);
                } else {
                  decode(minecraft, () -> Jpegs.read(jpeg), shape, then);
                }
              });
    }
  }

  private static void decode(
      Minecraft minecraft, Source source, Shape shape, Consumer<@Nullable NativeImage> then) {
    Util.backgroundExecutor()
        .execute(
            () -> {
              NativeImage image = smallerOrNull(source, shape);
              minecraft.execute(() -> then.accept(image));
            });
  }

  private static @Nullable NativeImage smallerOrNull(Source source, Shape shape) {
    try (NativeImage full = source.read()) {
      PhotoFit fit = shape.of(full.getWidth(), full.getHeight());
      NativeImage copy = new NativeImage(fit.shownWidth(), fit.shownHeight(), false);
      full.resizeSubRectTo(fit.x(), fit.y(), fit.width(), fit.height(), copy);
      return copy;
    } catch (IOException | RuntimeException unreadable) {
      // Deleted meanwhile, damaged or not a picture: it is shown as such.
      return null;
    }
  }

  private static NativeImage read(Path file) throws IOException {
    if (!PhotoFiles.readable(file)) {
      throw new IOException("not a screenshot: " + file);
    }
    try (InputStream in = Files.newInputStream(file)) {
      return NativeImage.read(in);
    }
  }
}
