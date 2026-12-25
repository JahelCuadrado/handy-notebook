package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.Card;
import com.einsteinmods.notebook.core.ItemRef;
import com.einsteinmods.notebook.core.LiveCard;
import com.einsteinmods.notebook.core.LiveColumn;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveIds;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The live board this player looks at, as {@link LiveClient} has it: every change goes to the
 * server and shows at once, and every item is followed by its id.
 */
final class LiveBoard implements BoardSource {
  private static final int GONE = -1;

  /** Whose board it is and what this player may do there. */
  record About(LiveUpdate.Entry entry) {}

  private final LiveClient live;
  private final NotebookStore store;
  private final About about;

  LiveBoard(LiveClient live, NotebookStore store, LiveUpdate.Entry entry) {
    this.live = live;
    this.store = store;
    this.about = new About(entry);
  }

  @Override
  public @Nullable Board board() {
    return live.shownBoard(about.entry().board());
  }

  private @Nullable LiveContent content() {
    return live.shownContent(about.entry().board());
  }

  @Override
  public List<Place> places() {
    LiveContent content = content();
    return content == null ? List.of() : content.places();
  }

  /** The board's places, then the player's own (one picked goes along with the card). */
  @Override
  public List<Place> linkablePlaces() {
    List<Place> places = new ArrayList<>(places());
    Set<String> known = new HashSet<>();
    places.forEach(place -> known.add(place.id()));
    for (Place place : store.notebook().places()) {
      if (known.add(place.id())) {
        places.add(place);
      }
    }
    return places;
  }

  @Override
  public Team team() {
    return live.team(about.entry().board());
  }

  private ItemRef ref(String card) {
    return new ItemRef(about.entry().board(), card);
  }

  @Override
  public boolean pinned(int column, int index) {
    return live.pins().pinned(ref(cardId(column, index)));
  }

  private @Nullable Place linked(Card card) {
    for (Place place : linkablePlaces()) {
      if (place.id().equals(card.place())) {
        return place;
      }
    }
    return null;
  }

  @Override
  public boolean editable() {
    return about.entry().role().canEdit() && content() != null;
  }

  @Override
  public boolean canAddCard() {
    LiveContent content = content();
    return content != null
        && editable()
        && content.cardCount() < NotebookLimits.MAX_CARDS_PER_BOARD;
  }

  private void change(BoardChange change) {
    live.change(about.entry().board(), change);
  }

  @Override
  public void rename(String title, String icon) {
    change(new BoardChange.RenameBoard(title, icon));
  }

  @Override
  public void addColumn(String title) {
    change(new BoardChange.AddColumn(LiveIds.newId(), title));
  }

  @Override
  public String columnKey(int index) {
    return columnId(index);
  }

  private String columnId(int index) {
    LiveContent content = content();
    return content == null || index >= content.columns().size()
        ? LiveIds.NONE
        : content.columns().get(index).id();
  }

  private String cardId(int column, int index) {
    LiveContent content = content();
    if (content == null || column >= content.columns().size()) {
      return LiveIds.NONE;
    }
    List<LiveCard> cards = content.columns().get(column).cards();
    return index < cards.size() ? cards.get(index).id() : LiveIds.NONE;
  }

  @Override
  public String editor(int column, int index) {
    return live.editor(cardId(column, index));
  }

  @Override
  public About about() {
    return about;
  }

  @Override
  public ColumnRef column(int index) {
    String id = columnId(index);
    return new ColumnRef() {
      @Override
      public int index() {
        LiveContent content = content();
        return content == null ? GONE : content.columnIndex(id);
      }

      @Override
      public void rename(String title) {
        change(new BoardChange.RenameColumn(id, title));
      }

      @Override
      public void delete() {
        change(new BoardChange.DeleteColumn(id));
      }

      @Override
      public void addCard(Card card, SaveAnswer answer) {
        live.save(
            about.entry().board(),
            new BoardChange.AddCard(id, LiveIds.newId(), card, linked(card)),
            answer);
      }

      @Override
      public void moveTo(int gap) {
        change(new BoardChange.MoveColumn(id, columnId(gap)));
      }
    };
  }

  private LiveContent.@Nullable Spot find(String card) {
    LiveContent content = content();
    return content == null ? null : content.find(card);
  }

  private @Nullable Card cardNow(String id) {
    LiveContent content = content();
    LiveContent.Spot spot = content == null ? null : content.find(id);
    return content == null || spot == null
        ? null
        : content.columns().get(spot.column()).cards().get(spot.card()).card();
  }

  @Override
  public CardRef card(int column, int index) {
    String id = cardId(column, index);
    return new CardRef() {
      @Override
      public int column() {
        LiveContent.Spot spot = find(id);
        return spot == null ? GONE : spot.column();
      }

      @Override
      public int index() {
        LiveContent.Spot spot = find(id);
        return spot == null ? GONE : spot.card();
      }

      @Override
      public void moveTo(int toColumn, int gap) {
        change(new BoardChange.MoveCard(id, columnId(toColumn), cardId(toColumn, gap)));
      }

      @Override
      public void setDone(boolean done) {
        change(new BoardChange.TickCard(id, done));
      }

      @Override
      public void setSubtaskDone(int subtask, boolean done) {
        Card card = cardNow(id);
        if (card != null && subtask < card.subtasks().size()) {
          String text = card.subtasks().get(subtask).text();
          change(new BoardChange.TickSubtask(id, subtask, text, done));
        }
      }

      @Override
      public void togglePin() {
        live.pins().toggle(ref(id));
      }
    };
  }

  /**
   * Someone else editing it, or a board only to look at, shows the card read-only; otherwise the
   * server is asked first, so two people never edit the same card.
   */
  @Override
  public void open(int column, int index, CardOpener opener) {
    LiveContent content = content();
    String id = cardId(column, index);
    if (content == null || id.isEmpty()) {
      return;
    }
    LiveColumn shown = content.columns().get(column);
    Card card = shown.cards().get(index).card();
    String editor = live.editor(id);
    if (!editable() || !editor.isEmpty()) {
      opener.read(card, editor);
      return;
    }
    live.requestEdit(about.entry().board(), id, new Request(id, opener));
  }

  /** What happens when the server answers whether this player can edit a card. */
  final class Request {
    private final String id;
    private final CardOpener opener;

    private Request(String id, CardOpener opener) {
      this.id = id;
      this.opener = opener;
    }

    String card() {
      return id;
    }

    /** Someone else was faster. */
    void taken(String editor) {
      Card card = cardNow(id);
      if (card != null) {
        opener.read(card, editor);
      }
    }

    /** This player edits it now, until saved, deleted or cancelled. */
    void granted() {
      Card card = cardNow(id);
      if (card == null) {
        live.endEdit();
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
              if (edited.equals(card)) {
                live.endEdit();
                answer.saved();
                return;
              }
              live.save(
                  about.entry().board(),
                  new BoardChange.ReplaceCard(id, edited, linked(edited)),
                  answer);
            }

            @Override
            public void delete() {
              change(new BoardChange.DeleteCard(id));
            }

            @Override
            public void cancel() {
              live.endEdit();
            }
          });
    }
  }
}
