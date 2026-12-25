package com.einsteinmods.notebook.server;

import com.einsteinmods.notebook.core.Landmark;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Which structure a block is in, as vanilla's location predicates find it ({@code
 * StructureManager#getStructureWithPieceAt}). Server thread only. Cost: nothing until asked; then
 * the few structures that reach that chunk.
 */
public final class Landmarks {
  private Landmarks() {}

  /** One the block is inside a piece of, else one it is between the pieces of, else null. */
  public static @Nullable Landmark at(ServerLevel level, BlockPos position) {
    StructureManager structures = level.structureManager();
    Registry<Structure> ids = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
    Landmark around = null;
    for (Map.Entry<Structure, LongSet> each : structures.getAllStructuresAt(position).entrySet()) {
      Identifier id = ids.getKey(each.getKey());
      Landmark landmark = id == null ? null : Landmark.ofStructure(id.toString());
      if (landmark == null) {
        continue;
      }
      List<StructureStart> starts = new ArrayList<>();
      structures.fillStartsForStructure(each.getKey(), each.getValue(), starts::add);
      for (StructureStart start : starts) {
        if (structures.structureHasPieceAt(position, start)) {
          return landmark;
        }
        if (landmark.isOpen() && start.getBoundingBox().isInside(position)) {
          around = landmark;
        }
      }
    }
    return around;
  }
}
