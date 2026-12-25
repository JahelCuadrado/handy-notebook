package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Place;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The board {@link BoardView} shows and changes, whoever keeps it: the player's own notebook
 * ({@link PrivateBoard}) or the server ({@link LiveBoard}). Drawing goes by column and card index,
 * as laid out now; anything that lasts longer (a drag, a dialog) holds a {@link ColumnRef} or
 * {@link CardRef}, which follows its item when others move it and knows when it is gone.
 */
interface BoardSource {
  /**
   * Hears whether a card was saved: at once for a private board, when the server answers for a live
   * one. Until then its editor keeps what was typed.
   */
  interface SaveAnswer {
    void saved();

    /**
     * It was not taken, and nothing changed.
     *
     * @param canRetry whether saving again may work
     * @return whether the player sees why; else they must be told some other way
     */
    boolean refused(Component why, boolean canRetry);
  }

  /** A column, wherever it is now. */
  interface ColumnRef {
    /** Its index now, or -1 when it is gone. */
    int index();

    void rename(String title);

    void delete();

    /** Adds a card at its end. */
    void addCard(Card card, SaveAnswer answer);

    /** Moves it to a gap between columns ({@code Board}'s gaps). */
    void moveTo(int gap);
  }

  /** A card, wherever it is now. */
  interface CardRef {
    /** Its column's index now, or -1 when it is gone. */
    int column();

    /** Its index in that column now, or -1 when it is gone. */
    int index();

    /** Moves it to a gap of a column ({@code Board}'s gaps). */
    void moveTo(int column, int gap);

    /** Marks it done or not, without opening it. */
    void setDone(boolean done);

    /** Ticks one of its subtasks or clears it, without opening the card. */
    void setSubtaskDone(int subtask, boolean done);

    /** Pins it to this player's game screen, or unpins it. */
    void togglePin();
  }

  /** What a card's editor does with it. */
  interface CardEditing {
    /** The card as it was when the editor opened. */
    Card card();

    void save(Card edited, SaveAnswer answer);

    void delete();

    /** The editor closed without saving. */
    void cancel();
  }

  /** Shows a card once it is known whether this player can edit it. */
  interface CardOpener {
    void edit(CardEditing editing);

    /**
     * Only shows it.
     *
     * @param editor who is editing it now, empty when that is not why
     */
    void read(Card card, String editor);
  }

  /** The board as it is now, or null while it is still on its way from the server. */
  @Nullable Board board();

  /** The places its cards link to are among these. */
  List<Place> places();

  /** The places a card's editor offers. */
  List<Place> linkablePlaces();

  /** Who its cards can be given to; {@link Team#NOBODY} for a private board. */
  Team team();

  /** Whether a card is pinned to this player's game screen. Not per frame. */
  boolean pinned(int column, int index);

  /** Whether this player can change it now. */
  boolean editable();

  boolean canAddCard();

  /** Gives the board a name and an icon (an item id, empty for none). */
  void rename(String title, String icon);

  void addColumn(String title);

  ColumnRef column(int index);

  CardRef card(int column, int index);

  /** What keeps a column's scroll when the columns change: the same column, the same key. */
  String columnKey(int index);

  /** The name of who else is editing a card, empty for nobody. Not per frame. */
  String editor(int column, int index);

  /** Opens a card: at once, or when the server answers. */
  void open(int column, int index, CardOpener opener);

  /** The live board's entry this is, or null for a private one. */
  LiveBoard.@Nullable About about();
}
