package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.Pin;
import com.einsteinmods.notebook.core.Place;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A board of the player's own notebook. Nobody else changes it, so a column is found by its index;
 * a card is found by identity ({@link Notebook#find}), so a dialog never saves over another card.
 * The board itself too ({@link Notebook#indexOf}): with a dialog open, another board may leave the
 * notebook to become a live one, and every index after it changes.
 */
final class PrivateBoard implements BoardSource {
  private static final int GONE = -1;
  private static final Component NOT_THERE = Component.translatable("notebook.live.refused.gone");

  private final NotebookStore store;
  private final LiveClient live;

  /** The board as it is in the notebook, kept up with the changes made here. */
  private Board board;

  /**
   * @param index the board's index in the notebook now
   */
  PrivateBoard(NotebookStore store, LiveClient live, int index) {
    this.store = store;
    this.live = live;
    this.board = store.notebook().boards().get(index);
  }

  /** Its index now, or -1 when it left the notebook. */
  private int boardIndex() {
    return store.notebook().indexOf(board);
  }

  @Override
  public Board board() {
    return board;
  }

  @Override
  public List<Place> places() {
    return store.notebook().places();
  }

  @Override
  public List<Place> linkablePlaces() {
    return store.notebook().places();
  }

  @Override
  public Team team() {
    return Team.NOBODY;
  }

  @Override
  public boolean pinned(int column, int index) {
    return board().columns().get(column).cards().get(index).pin() != null;
  }

  /** Not while the server is taking it: what changed then would be left behind. */
  @Override
  public boolean editable() {
    return store.editable() && boardIndex() != GONE && !live.converting(board);
  }

  @Override
  public boolean canAddCard() {
    return editable() && store.notebook().canAddCard(boardIndex());
  }

  @Override
  public void rename(String title, String icon) {
    replace(board().withLook(title, icon));
  }

  @Override
  public void addColumn(String title) {
    replace(board().withColumnAdded(title));
  }

  private void replace(Board next) {
    if (editable()) {
      store.update(store.notebook().withBoardReplaced(boardIndex(), next));
      board = next;
    }
  }

  @Override
  public String columnKey(int column) {
    return Integer.toString(column);
  }

  @Override
  public String editor(int column, int card) {
    return "";
  }

  @Override
  public LiveBoard.@Nullable About about() {
    return null;
  }

  @Override
  public ColumnRef column(int column) {
    return new ColumnRef() {
      @Override
      public int index() {
        return column < board().columns().size() ? column : GONE;
      }

      @Override
      public void rename(String title) {
        replace(board().withColumnRenamed(column, title));
      }

      @Override
      public void delete() {
        replace(board().withColumnRemoved(column));
      }

      @Override
      public void addCard(Card card, SaveAnswer answer) {
        if (!editable()) {
          answer.refused(NOT_THERE, false);
          return;
        }
        int index = boardIndex();
        store.update(store.notebook().withCardAdded(index, column, card));
        board = store.notebook().boards().get(index);
        answer.saved();
      }

      @Override
      public void moveTo(int gap) {
        replace(board().withColumnMoved(column, gap));
      }
    };
  }

  @Override
  public CardRef card(int column, int index) {
    Card card = board().columns().get(column).cards().get(index);
    return new CardRef() {
      @Override
      public int column() {
        Notebook.CardPlace place = store.notebook().find(card);
        return place == null ? GONE : place.column();
      }

      @Override
      public int index() {
        Notebook.CardPlace place = store.notebook().find(card);
        return place == null ? GONE : place.card();
      }

      @Override
      public void moveTo(int toColumn, int gap) {
        Notebook.CardPlace place = store.notebook().find(card);
        if (place != null) {
          replace(board().withCardMoved(place.column(), place.card(), toColumn, gap));
        }
      }

      @Override
      public void setDone(boolean done) {
        replaceCard(card.withDone(done));
      }

      @Override
      public void setSubtaskDone(int subtask, boolean done) {
        replaceCard(card.withSubtaskDone(subtask, done));
      }

      @Override
      public void togglePin() {
        Pin next = store.toggled(card.pin());
        if (next != card.pin()) {
          replaceCard(card.withPin(next));
        }
      }

      private void replaceCard(Card next) {
        Notebook.CardPlace place = store.notebook().find(card);
        if (place != null) {
          replace(board().withCardReplaced(place.column(), place.card(), next));
        }
      }
    };
  }

  @Override
  public void open(int column, int index, CardOpener opener) {
    Card card = board().columns().get(column).cards().get(index);
    if (!editable()) {
      opener.read(card, "");
      return;
    }
    opener.edit(
        new CardEditing() {
          @Override
          public Card card() {
            return card;
          }

          @Override
          public void save(Card edited, SaveAnswer answer) {
            Notebook.CardPlace place = store.notebook().find(card);
            if (place == null) {
              answer.refused(NOT_THERE, false);
              return;
            }
            store.update(store.notebook().withCardReplaced(place, edited));
            answer.saved();
          }

          @Override
          public void delete() {
            Notebook.CardPlace place = store.notebook().find(card);
            if (place != null) {
              store.update(store.notebook().withCardRemoved(place));
            }
          }

          @Override
          public void cancel() {}
        });
  }
}
