package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.ItemRef;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The places the Coordinates section shows and changes: the player's own, or a shared list's. */
sealed interface PlacesSource {
  List<Place> places();

  boolean editable();

  /** The place as something pinned to the game screen names it. */
  ItemRef ref(Place place);

  void add(Place place);

  /** Replaces the place with the same id. */
  void replace(Place place);

  void remove(String id);

  default boolean canAdd() {
    return editable() && places().size() < NotebookLimits.MAX_PLACES;
  }

  /** The notebook's own. A place is found by its id, so one gone meanwhile changes nothing. */
  record Own(NotebookStore store) implements PlacesSource {
    @Override
    public List<Place> places() {
      return store.notebook().places();
    }

    @Override
    public ItemRef ref(Place place) {
      return ItemRef.ownPlace(place.id());
    }

    @Override
    public boolean editable() {
      return store.editable();
    }

    @Override
    public void add(Place place) {
      if (canAdd()) {
        store.update(store.notebook().withPlaceAdded(place));
      }
    }

    @Override
    public void replace(Place place) {
      Notebook notebook = store.notebook();
      int index = notebook.placeIndex(place.id());
      if (index >= 0) {
        store.update(notebook.withPlaceReplaced(index, place));
      }
    }

    @Override
    public void remove(String id) {
      Notebook notebook = store.notebook();
      int index = notebook.placeIndex(id);
      if (index >= 0) {
        store.update(notebook.withPlaceRemoved(index));
      }
    }
  }

  /** A list shared in real time: every change goes to the server, and the last one wins. */
  record Shared(LiveClient live, LiveUpdate.Entry entry) implements PlacesSource {
    /** The list, or null until the server sends it. */
    @Nullable LiveContent content() {
      return live.shownContent(entry.board());
    }

    @Override
    public List<Place> places() {
      LiveContent content = content();
      return content == null ? List.of() : content.places();
    }

    @Override
    public ItemRef ref(Place place) {
      return new ItemRef(entry.board(), place.id());
    }

    @Override
    public boolean editable() {
      return entry.role().canEdit() && content() != null;
    }

    @Override
    public void add(Place place) {
      live.change(entry.board(), new BoardChange.AddPlaces(List.of(place)));
    }

    @Override
    public void replace(Place place) {
      live.change(entry.board(), new BoardChange.ReplacePlace(place));
    }

    @Override
    public void remove(String id) {
      live.change(entry.board(), new BoardChange.DeletePlace(id));
    }
  }
}
