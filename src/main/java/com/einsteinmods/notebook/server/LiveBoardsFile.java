package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.NotebookFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/**
 * The live boards' file in the world's save ({@code data/notebook/live_boards.dat}): compressed NBT
 * with a version. Each board is a byte array of JSON, not an NBT string (those stop at 64 KB), and
 * on its own, so one that does not read never takes the others with it.
 *
 * <p>Not vanilla's {@code SavedData}: {@code SavedDataStorage#tryWrite} writes straight over the
 * file ({@code NbtIo#writeCompressed}), so a crash meanwhile would lose every board, and their
 * owners no longer have a copy. Here a whole new file takes the old one's place.
 */
final class LiveBoardsFile {
  static final int VERSION = 1;
  static final String PATH = "notebook/live_boards.dat";
  private static final String VERSION_KEY = "version";
  private static final String BOARDS = "boards";
  private static final String NOTICES = "notices";

  /** What a file holds; {@code newer} when a later version of the mod wrote it. */
  record Read(LiveHub.Saved saved, boolean newer) {}

  private LiveBoardsFile() {}

  /**
   * @throws IOException when it cannot be read or is damaged
   */
  static Read read(Path file) throws IOException {
    CompoundTag tag;
    try {
      tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
    } catch (RuntimeException damaged) {
      // Vanilla reports some damaged tags as crashes (ReportedException, NbtException).
      throw new IOException("Damaged NBT", damaged);
    }
    int version = tag.getIntOr(VERSION_KEY, 0);
    if (version < 1) {
      throw new IOException("No version");
    }
    return new Read(
        new LiveHub.Saved(arrays(tag, BOARDS), arrays(tag, NOTICES)), version > VERSION);
  }

  static void write(Path file, LiveHub.Saved saved) throws IOException {
    CompoundTag tag = new CompoundTag();
    tag.putInt(VERSION_KEY, VERSION);
    tag.put(BOARDS, list(saved.boards()));
    tag.put(NOTICES, list(saved.notices()));
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    NbtIo.writeCompressed(tag, bytes);
    NotebookFile.writeAtomically(file, bytes.toByteArray());
  }

  private static List<byte[]> arrays(CompoundTag tag, String key) {
    List<byte[]> arrays = new ArrayList<>();
    for (Tag each : tag.getListOrEmpty(key)) {
      if (each instanceof ByteArrayTag bytes) {
        arrays.add(bytes.getAsByteArray());
      }
    }
    return arrays;
  }

  private static ListTag list(List<byte[]> arrays) {
    ListTag list = new ListTag();
    for (byte[] each : arrays) {
      list.add(new ByteArrayTag(each));
    }
    return list;
  }
}
