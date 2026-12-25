package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Followed;
import com.einsteinmods.notebook.core.ItemPin;
import com.einsteinmods.notebook.core.ItemRef;
import com.einsteinmods.notebook.core.LiveRequest;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.Pin;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * What the pins of places and shared things show. The notebook keeps only their ids; a shared card
 * or place is asked of the server, which tells of every change while it is pinned, its board open
 * or not ({@link LiveRequest.Follow}).
 *
 * <p>Client thread only. Cost: per tick, one comparison of references; the server is asked again
 * only when what is pinned changes, never when a pin moves.
 */
final class LivePins {
  private static final Component OLD_SERVER = Component.translatable("notebook.pin.server");

  private final LiveClient live;
  private final NotebookStore store;
  private final Map<ItemRef, Followed> known = new HashMap<>();

  /** What the server was last asked to follow, or null before the first time. */
  private @Nullable List<ItemRef> asked;

  /** The notebook {@link #asked} was made from. */
  private @Nullable Notebook askedFrom;

  /** Whether the server follows pins: Handy Notebook 0.1.0 has shared boards but not this. */
  private boolean followed;

  private int stamp;

  LivePins(LiveClient live, NotebookStore store) {
    this.live = live;
    this.store = store;
  }

  /** A new connection: nothing is known yet. */
  void joined() {
    known.clear();
    asked = null;
    askedFrom = null;
    followed = false;
    stamp++;
  }

  /** {@code ClientTickEvents.END_CLIENT_TICK}. */
  void tick() {
    Notebook notebook = store.notebook();
    if (notebook == askedFrom || !live.greeted()) {
      return;
    }
    askedFrom = notebook;
    List<ItemRef> items =
        notebook.itemPins().stream().map(ItemPin::ref).filter(ItemRef::live).toList();
    if (!items.equals(asked)) {
      asked = items;
      known.keySet().retainAll(items);
      live.send(new LiveRequest.Follow(items));
    }
  }

  /** Changes whenever what {@link #now} answers may have. */
  int stamp() {
    return stamp;
  }

  /** What something shared says now, or null until the server tells. */
  @Nullable Followed now(ItemRef ref) {
    return known.get(ref);
  }

  void following() {
    followed = true;
  }

  void received(Minecraft minecraft, LiveUpdate.Item item) {
    if (asked == null || !asked.contains(item.ref())) {
      return; // Unpinned while it was on its way.
    }
    if (item.now().gone()) {
      store.update(store.notebook().withItemPin(item.ref(), null));
      store.saveIfDirty(minecraft);
    } else {
      known.put(item.ref(), item.now());
      stamp++;
    }
  }

  /** The player no longer has a live board: nothing of it can be shown. */
  void unlisted(Minecraft minecraft, String board) {
    Notebook notebook = store.notebook();
    Notebook next = notebook.withoutPinsOf(board);
    if (next != notebook) {
      store.update(next);
      store.saveIfDirty(minecraft);
    }
  }

  boolean pinned(ItemRef ref) {
    return store.notebook().itemPin(ref) != null;
  }

  /** Pins a place or a shared thing, or unpins it; the player is told when it cannot be. */
  void toggle(ItemRef ref) {
    if (ref.item().isEmpty()) {
      return;
    }
    if (pinned(ref)) {
      store.update(store.notebook().withItemPin(ref, null));
    } else if (ref.live() && !followed) {
      LiveClient.tell(Minecraft.getInstance(), OLD_SERVER, false);
    } else {
      Pin pin = store.newPin();
      if (pin != null) {
        store.update(store.notebook().withItemPin(ref, pin));
      }
    }
  }
}
