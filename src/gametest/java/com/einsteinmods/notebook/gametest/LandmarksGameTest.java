package com.einsteinmods.notebook.gametest;

import com.einsteinmods.notebook.core.BiomeIcons;
import com.einsteinmods.notebook.core.Landmark;
import com.einsteinmods.notebook.server.Landmarks;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.SwampHutPiece;

/** What a quickly saved place is named after, against the game's own structures and biomes. */
public final class LandmarksGameTest {
  /** Named after nothing: they would tell the player about something they have not found. */
  private static final Set<String> SECRET =
      Set.of("minecraft:buried_treasure", "minecraft:nether_fossil");

  /** Where {@link SwampHutPiece} puts itself. */
  private static final int PIECE_BOTTOM = 64;

  private static final int HIGH = 200;

  @GameTest
  public void everyVanillaStructureHasANameOrIsSecret(GameTestHelper helper) {
    Set<Landmark> found = EnumSet.noneOf(Landmark.class);
    for (Identifier id :
        helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE).keySet()) {
      if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
        Landmark landmark = Landmark.ofStructure(id.toString());
        helper.assertTrue(
            landmark == null == SECRET.contains(id.toString()), id + " is " + landmark);
        if (landmark != null) {
          found.add(landmark);
        }
      }
    }
    helper.assertTrue(
        found.equals(EnumSet.allOf(Landmark.class)), "each is in the game, found " + found);
    helper.succeed();
  }

  @GameTest
  public void everyVanillaBiomeAndStructureHasAnIcon(GameTestHelper helper) {
    for (Identifier id :
        helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).keySet()) {
      if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
        assertItem(helper, id.toString(), BiomeIcons.of(id.toString()));
      }
    }
    for (Landmark landmark : Landmark.values()) {
      assertItem(helper, landmark.id(), landmark.icon());
    }
    helper.succeed();
  }

  private static void assertItem(GameTestHelper helper, String what, String icon) {
    Identifier id = Identifier.tryParse(icon);
    helper.assertTrue(
        id != null && !icon.isEmpty() && BuiltInRegistries.ITEM.containsKey(id),
        "the icon of " + what + " is an item, was \"" + icon + "\"");
  }

  @GameTest
  public void aPieceCountsAndTheRoomBetweenThemOnlyInAnOpenOne(GameTestHelper helper) {
    ServerLevel level = helper.getLevel();
    BlockPos corner = new BlockPos(helper.absolutePos(BlockPos.ZERO).getX(), HIGH, 4_000);
    BlockPos first = corner;
    BlockPos second = corner.offset(30, 0, 0);
    BlockPos between = corner.offset(15, 1, 1);

    put(level, "fortress", first, second);
    assertAt(helper, first, Landmark.FORTRESS);
    assertAt(helper, second, Landmark.FORTRESS);
    assertAt(helper, between, null);
    assertAt(helper, first.above(20), null);

    put(level, "village_plains", first, second);
    assertAt(helper, between, Landmark.VILLAGE);
    assertAt(helper, corner.offset(15, 20, 1), null);

    put(level, "buried_treasure", corner.offset(0, 40, 0));
    assertAt(helper, corner.offset(0, 40, 0), null);
    helper.succeed();
  }

  private static void assertAt(GameTestHelper helper, BlockPos position, Landmark expected) {
    Landmark landmark = Landmarks.at(helper.getLevel(), position);
    helper.assertTrue(landmark == expected, "expected " + expected + ", was " + landmark);
  }

  /** Marks a structure in the world as generation does, with a small piece at each corner. */
  static void put(ServerLevel level, String structureId, BlockPos... corners) {
    Structure structure =
        level
            .registryAccess()
            .lookupOrThrow(Registries.STRUCTURE)
            .getValueOrThrow(
                ResourceKey.create(
                    Registries.STRUCTURE, Identifier.withDefaultNamespace(structureId)));
    List<StructurePiece> pieces = new ArrayList<>();
    for (BlockPos corner : corners) {
      StructurePiece piece =
          new SwampHutPiece(RandomSource.create(0), corner.getX(), corner.getZ());
      piece.move(0, corner.getY() - PIECE_BOTTOM, 0);
      pieces.add(piece);
    }
    ChunkPos home = ChunkPos.containing(corners[0]);
    StructureStart start =
        new StructureStart(structure, home, 0, new PiecesContainer(List.copyOf(pieces)));
    level.getChunk(home.x(), home.z()).setStartForStructure(structure, start);
    BlockPos last = corners[corners.length - 1];
    for (int x = home.x(); x <= ChunkPos.containing(last).x(); x++) {
      level.getChunk(x, home.z()).addReferenceForStructure(structure, home.pack());
    }
  }
}
