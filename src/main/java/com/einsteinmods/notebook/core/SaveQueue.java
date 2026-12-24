package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * What of a notebook kept by the server is not saved yet. One save is on its way at a time: changes
 * made meanwhile go together in the next one, so a slow server gets fewer saves, never a pile of
 * them. A failed save is not tried again by itself, only with the next change or on asking.
 */
public final class SaveQueue {
  private final List<Consumer<Boolean>> waiting = new ArrayList<>();
  private long version;
  private long stored;
  private long sent;
  private int number;
  private boolean inFlight;

  /** The notebook changed. */
  public void changed() {
    version++;
  }

  /** Whether some change is not known to be on the server's disk. */
  public boolean unsaved() {
    return stored != version;
  }

  /** Whether the notebook should be sent now. */
  public boolean due() {
    return unsaved() && !inFlight;
  }

  /** The notebook is being sent as it is now. */
  public void sending(int saveNumber) {
    inFlight = true;
    number = saveNumber;
    sent = version;
  }

  /**
   * The server answered save {@code saveNumber}.
   *
   * @return false when that save is not the one on its way (nothing changes)
   */
  public boolean answered(int saveNumber, boolean onDisk) {
    if (!inFlight || saveNumber != number) {
      return false;
    }
    inFlight = false;
    if (!onDisk) {
      failed();
      return true;
    }
    stored = sent;
    if (!unsaved()) {
      tell(true);
    }
    return true;
  }

  /** Whoever waits is told that what they wait for is not saved. */
  public void failed() {
    tell(false);
  }

  /** {@code done} hears once whether everything changed up to now was saved. */
  public void whenStored(Consumer<Boolean> done) {
    if (unsaved()) {
      waiting.add(done);
    } else {
      done.accept(true);
    }
  }

  private void tell(boolean onDisk) {
    List<Consumer<Boolean>> told = List.copyOf(waiting);
    waiting.clear();
    told.forEach(each -> each.accept(onDisk));
  }
}
