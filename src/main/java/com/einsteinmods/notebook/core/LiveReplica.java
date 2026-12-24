package com.einsteinmods.notebook.core;

import java.util.ArrayDeque;
import java.util.Iterator;
import org.jspecify.annotations.Nullable;

/**
 * A client's copy of the live board it looks at. Its own changes show at once ({@link #change}) on
 * top of what the server confirmed, and the server's answers and the others' changes arrive in one
 * order for everyone: when no answer is pending, what is shown is exactly the server's board.
 *
 * <p>Revisions count the server's changes. One that does not follow the last means something was
 * missed: the copy is {@link #stale} until {@link #reset} with the whole board.
 *
 * <p>Cost: per change, one {@link LiveContent#apply} plus one per own change still unanswered.
 */
public final class LiveReplica {
  private record Pending(int number, BoardChange change) {}

  private final ArrayDeque<Pending> pending = new ArrayDeque<>();
  private LiveContent confirmed;
  private LiveContent shown;
  private long revision;
  private boolean stale;

  public LiveReplica(LiveContent content, long revision) {
    this.confirmed = content;
    this.shown = content;
    this.revision = revision;
  }

  /** What to draw: the confirmed board with this client's unanswered changes. */
  public LiveContent shown() {
    return shown;
  }

  public long revision() {
    return revision;
  }

  /** Whether a change was missed: the whole board must be asked for again. */
  public boolean stale() {
    return stale;
  }

  /**
   * Shows this client's change {@code number} before the server answers.
   *
   * @return why it cannot be made (then nothing changed and it must not be sent), or null
   */
  public @Nullable LiveRefusal change(int number, BoardChange change) {
    return switch (shown.apply(change)) {
      case LiveContent.Outcome.Applied(LiveContent content) -> {
        pending.add(new Pending(number, change));
        shown = content;
        yield null;
      }
      case LiveContent.Outcome.Refused(LiveRefusal why) -> why;
    };
  }

  /** Someone else's change took the board to {@code newRevision}. */
  public void changed(long newRevision, BoardChange change) {
    if (!stale) {
      confirm(newRevision, change);
      show();
    }
  }

  /** The server applied this client's change {@code number}, taking the board to a revision. */
  public void applied(long newRevision, int number) {
    BoardChange change = answered(number);
    if (!stale) {
      if (change == null) {
        stale = true;
      } else {
        confirm(newRevision, change);
      }
    }
    show();
  }

  /** The server did not take this client's change {@code number}: it is undone here. */
  public void refused(int number) {
    if (answered(number) != null) {
      show();
    }
  }

  /** The whole board as the server has it now. */
  public void reset(LiveContent content, long newRevision) {
    confirmed = content;
    revision = newRevision;
    stale = false;
    show();
  }

  private void confirm(long newRevision, BoardChange change) {
    if (newRevision == revision + 1
        && confirmed.apply(change) instanceof LiveContent.Outcome.Applied(LiveContent content)) {
      confirmed = content;
      revision = newRevision;
    } else {
      stale = true;
    }
  }

  /** Takes change {@code number} out of the unanswered ones, or null when it is not there. */
  private @Nullable BoardChange answered(int number) {
    for (Iterator<Pending> each = pending.iterator(); each.hasNext(); ) {
      Pending next = each.next();
      if (next.number() == number) {
        each.remove();
        return next.change();
      }
    }
    return null;
  }

  /** Rebuilds what is shown; an own change that no longer applies is left out (it is refused). */
  private void show() {
    LiveContent next = confirmed;
    for (Pending each : pending) {
      if (next.apply(each.change()) instanceof LiveContent.Outcome.Applied(LiveContent content)) {
        next = content;
      }
    }
    shown = next;
  }
}
