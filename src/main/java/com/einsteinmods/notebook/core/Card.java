package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A card of a board column: a one-line title, a free text, whether it is done, and optionally a
 * colour, an icon (an item id such as {@code minecraft:diamond}, empty for none) and a checklist of
 * subtasks, and the id of the {@link Place} it is linked to (empty for none). Built cleaned ({@link
 * NotebookLimits}), so every card in memory is valid: blank subtasks are dropped (as the editor
 * does), so the "done/total" count only counts real ones. A link to a place that no longer exists
 * is kept but shows nothing ({@link Notebook#place} finds no place for it): a whitelisted id is
 * harmless, and keeping it is simpler than finding every linked card on delete. The card editor
 * drops it the next time the card is saved.
 *
 * <p>On a live board a card can also be given to people (in the order they were added), and each
 * subtask to one. Only {@link LiveJson} carries them: a private notebook and a shared copy have
 * nobody to give a card to. Someone may no longer be on the board: whoever draws them checks.
 *
 * <p>A card of the player's own notebook can be pinned to the game screen ({@link Pin}, null when
 * it is not): only the notebook's file carries it, never a share nor a live board.
 */
public record Card(
    String title,
    String text,
    boolean done,
    @Nullable Dye color,
    String icon,
    List<Subtask> subtasks,
    String place,
    List<UUID> people,
    @Nullable Pin pin) {
  public Card {
    title = NotebookLimits.title(title);
    text = NotebookLimits.text(text);
    icon = NotebookLimits.itemId(icon);
    subtasks = kept(subtasks);
    place = NotebookLimits.placeId(place);
    people = distinct(people);
  }

  /** Each person once, at most {@link NotebookLimits#MAX_CARD_PEOPLE}. */
  private static List<UUID> distinct(List<UUID> people) {
    if (people.isEmpty()) {
      return List.of();
    }
    return new LinkedHashSet<>(people).stream().limit(NotebookLimits.MAX_CARD_PEOPLE).toList();
  }

  /** The non-blank subtasks, at most {@link NotebookLimits#MAX_SUBTASKS}. */
  private static List<Subtask> kept(List<Subtask> subtasks) {
    List<Subtask> kept = new ArrayList<>(Math.min(subtasks.size(), NotebookLimits.MAX_SUBTASKS));
    for (Subtask subtask : subtasks) {
      if (kept.size() == NotebookLimits.MAX_SUBTASKS) {
        break;
      }
      if (!subtask.text().isEmpty()) {
        kept.add(subtask);
      }
    }
    return List.copyOf(kept);
  }

  /** A card not pinned to the game screen. */
  public Card(
      String title,
      String text,
      boolean done,
      @Nullable Dye color,
      String icon,
      List<Subtask> subtasks,
      String place,
      List<UUID> people) {
    this(title, text, done, color, icon, subtasks, place, people, null);
  }

  /** A card given to nobody. */
  public Card(
      String title,
      String text,
      boolean done,
      @Nullable Dye color,
      String icon,
      List<Subtask> subtasks,
      String place) {
    this(title, text, done, color, icon, subtasks, place, List.of());
  }

  /** A card linked to no place. */
  public Card(
      String title,
      String text,
      boolean done,
      @Nullable Dye color,
      String icon,
      List<Subtask> subtasks) {
    this(title, text, done, color, icon, subtasks, "");
  }

  /** A plain card: no colour, icon, subtasks or place. */
  public Card(String title, String text, boolean done) {
    this(title, text, done, null, "", List.of());
  }

  public Card withDone(boolean isDone) {
    return new Card(title, text, isDone, color, icon, subtasks, place, people, pin);
  }

  /** The same card with subtask {@code index} ticked or not. */
  public Card withSubtaskDone(int index, boolean isDone) {
    List<Subtask> next = new ArrayList<>(subtasks);
    Subtask old = next.get(index);
    next.set(index, new Subtask(old.text(), isDone, old.person()));
    return new Card(title, text, done, color, icon, next, place, people, pin);
  }

  /** The same card pinned to the game screen there, or not (null). */
  public Card withPin(@Nullable Pin newPin) {
    return new Card(title, text, done, color, icon, subtasks, place, people, newPin);
  }

  /** The same card linked to the place with this id (empty for none). */
  public Card withPlace(String newPlace) {
    return new Card(title, text, done, color, icon, subtasks, newPlace, people, pin);
  }

  /** The same card given to nobody, nor any of its subtasks. */
  public Card withoutPeople() {
    boolean given = !people.isEmpty();
    List<Subtask> next = new ArrayList<>(subtasks.size());
    for (Subtask subtask : subtasks) {
      given |= subtask.person() != null;
      next.add(new Subtask(subtask.text(), subtask.done()));
    }
    return given ? new Card(title, text, done, color, icon, next, place, List.of(), pin) : this;
  }

  /**
   * Who has something to do here that they did not have in {@code before} (null for a new card):
   * the card itself, or more of its subtasks. Renaming or moving a subtask gives nobody anything.
   */
  public Set<UUID> newlyGiven(@Nullable Card before) {
    Set<UUID> given = new HashSet<>(people);
    if (before != null) {
      before.people.forEach(given::remove);
    }
    for (Subtask subtask : subtasks) {
      UUID person = subtask.person();
      if (person != null && subtasksOf(person) > (before == null ? 0 : before.subtasksOf(person))) {
        given.add(person);
      }
    }
    return given;
  }

  private int subtasksOf(UUID person) {
    int count = 0;
    for (Subtask subtask : subtasks) {
      if (person.equals(subtask.person())) {
        count++;
      }
    }
    return count;
  }

  /** How many subtasks are ticked (shown as "done/total" next to {@code subtasks().size()}). */
  public int subtasksDone() {
    int count = 0;
    for (Subtask subtask : subtasks) {
      if (subtask.done()) {
        count++;
      }
    }
    return count;
  }
}
