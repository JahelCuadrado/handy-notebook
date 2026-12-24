package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LiveUpdate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/**
 * Who a card of a live board can be given to: everyone on it, this player first. Made anew when the
 * server tells who is on the board, never changed, so the same object means the same people. A
 * private board has {@link #NOBODY}.
 */
final class Team {
  static final Team NOBODY = new Team(List.of());

  private static final int OPAQUE_WHITE = 0xFFFFFFFF;

  /**
   * @param label the name, with "(you)" for this player
   * @param tooltip the label, ready to show
   */
  record Person(
      UUID id, Component label, List<FormattedCharSequence> tooltip, Supplier<PlayerSkin> skin) {
    void extractFace(GuiGraphicsExtractor graphics, int x, int y, int size) {
      PlayerFaceExtractor.extractRenderState(graphics, skin.get(), x, y, size, OPAQUE_WHITE);
    }
  }

  private final List<Person> people;

  private Team(List<Person> people) {
    this.people = List.copyOf(people);
  }

  static Team of(List<LiveUpdate.Face> faces, @Nullable UUID self, LiveClient live) {
    List<Person> people = new ArrayList<>(faces.size());
    for (LiveUpdate.Face face : faces) {
      boolean me = face.player().equals(self);
      Component label =
          me
              ? Component.translatable("notebook.people.you", face.name())
              : Component.literal(face.name());
      people.add(
          me ? 0 : people.size(),
          new Person(
              face.player(), label, List.of(label.getVisualOrderText()), live.skin(face.player())));
    }
    return new Team(people);
  }

  boolean isEmpty() {
    return people.isEmpty();
  }

  List<Person> people() {
    return people;
  }

  /** Someone on the board, or null for nobody and for whoever is not on it. */
  @Nullable Person find(@Nullable UUID id) {
    if (id != null) {
      for (Person person : people) {
        if (person.id().equals(id)) {
          return person;
        }
      }
    }
    return null;
  }

  /** Those of {@code ids} who are on the board, in the same order. */
  List<Person> among(Collection<UUID> ids) {
    List<Person> found = new ArrayList<>(ids.size());
    for (UUID id : ids) {
      Person person = find(id);
      if (person != null) {
        found.add(person);
      }
    }
    return found;
  }
}
