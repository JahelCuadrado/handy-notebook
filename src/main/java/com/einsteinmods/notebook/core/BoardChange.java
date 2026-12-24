package com.einsteinmods.notebook.core;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One change to a live board (or list of places, or album: {@link LiveKind}), naming its targets by
 * id ({@link LiveIds}), so it means the same after any other change. Applied by {@link
 * LiveContent#apply}, the same way by the server and by everyone looking at the board: applying the
 * same changes in the same order gives the same board.
 *
 * <p>"Before" ids name the item the moved one goes in front of; {@link LiveIds#NONE}, or an item
 * that is no longer there, means the end.
 */
public sealed interface BoardChange {
  /** Gives the board a name and an icon (an item id, empty for none). */
  record RenameBoard(String title, String icon) implements BoardChange {}

  /** Adds an empty column at the right end. */
  record AddColumn(String column, String title) implements BoardChange {}

  record RenameColumn(String column, String title) implements BoardChange {}

  record MoveColumn(String column, String before) implements BoardChange {}

  /** Deletes a column with its cards. */
  record DeleteColumn(String column) implements BoardChange {}

  /**
   * Adds a card at the end of a column.
   *
   * @param place the place the card links to, when the board may not have it yet
   */
  record AddCard(String column, String card, Card content, @Nullable Place place)
      implements BoardChange {}

  /**
   * Replaces what a card says.
   *
   * @param place the place the card links to, when the board may not have it yet
   */
  record ReplaceCard(String card, Card content, @Nullable Place place) implements BoardChange {}

  /** Marks a card done or not; the rest of it stays as it is. */
  record TickCard(String card, boolean done) implements BoardChange {}

  /**
   * Ticks one subtask or clears it, so two people ticking different ones never undo each other.
   *
   * @param text what the subtask says: if another is at {@code index} by now, nothing is ticked
   */
  record TickSubtask(String card, int index, String text, boolean done) implements BoardChange {}

  record MoveCard(String card, String column, String before) implements BoardChange {}

  record DeleteCard(String card) implements BoardChange {}

  /** Adds places at the end of a list of places; those it already has, by id, stay as they are. */
  record AddPlaces(List<Place> places) implements BoardChange {
    public AddPlaces {
      places = List.copyOf(places);
    }
  }

  /** Replaces the place with the same id. */
  record ReplacePlace(Place place) implements BoardChange {}

  record DeletePlace(String place) implements BoardChange {}

  /**
   * Adds a picture at the end of an album. Only the server makes it, once it has the picture on
   * disk ({@link LiveRequest.AddPhoto}): it is refused when a client asks for it.
   */
  record AddPhoto(LivePhoto photo) implements BoardChange {}

  record DeletePhoto(String photo) implements BoardChange {}
}
