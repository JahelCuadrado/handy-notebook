package com.einsteinmods.notebook.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the server tells a client about live boards. Read by {@link LiveMessages}. */
public sealed interface LiveUpdate {
  /** A live board in the player's list. */
  record Entry(
      String board,
      String title,
      String icon,
      UUID ownerId,
      String owner,
      LiveRole role,
      LiveKind kind) {
    /** A board of cards. */
    public Entry(
        String board, String title, String icon, UUID ownerId, String owner, LiveRole role) {
      this(board, title, icon, ownerId, owner, role, LiveKind.BOARD);
    }
  }

  /** Someone on a board: a member, or invited and not accepted yet. */
  record Member(UUID player, String name, LiveRole role, boolean invited) {}

  /** Someone on a board (its owner or a member, never just invited), as everyone looking sees. */
  record Face(UUID player, String name, boolean looking) {}

  /** Why a board left the player's list. */
  enum Reason {
    /** The owner took this player out. */
    REMOVED,
    /** The owner stopped sharing it. */
    STOPPED,
    /** The player left it. */
    LEFT,
    /** The player is its owner and has it back. */
    RETURNED;

    private static final Reason[] ALL = values();

    static Reason fromIndex(int index) {
      return index >= 0 && index < ALL.length ? ALL[index] : REMOVED;
    }
  }

  /** Every live board the player has (the answer to {@link LiveRequest.Hello}). */
  record Boards(List<Entry> entries) implements LiveUpdate {
    public Boards {
      entries = List.copyOf(entries);
    }
  }

  /** One board of the list is new or changed its name, icon, owner's name or permission. */
  record Listed(Entry entry) implements LiveUpdate {}

  /** One of the list is no longer there. */
  record Unlisted(String board, Reason reason, String title, String owner, LiveKind kind)
      implements LiveUpdate {
    /** A board of cards. */
    public Unlisted(String board, Reason reason, String title, String owner) {
      this(board, reason, title, owner, LiveKind.BOARD);
    }
  }

  /**
   * The whole board (its content is sent along), at a revision.
   *
   * @param editors the cards being edited and by whom, by card id
   */
  record Snapshot(String board, long revision, Map<String, String> editors) implements LiveUpdate {
    public Snapshot {
      editors = Map.copyOf(editors);
    }
  }

  /** Someone else's change, which takes the board to {@code revision}. */
  record Changed(String board, long revision, BoardChange change) implements LiveUpdate {}

  /** This client's change {@code number} was applied and takes the board to {@code revision}. */
  record Applied(String board, long revision, int number) implements LiveUpdate {}

  /**
   * A request was not taken.
   *
   * @param number the change's or creation's number, 0 for any other request
   * @param who who is editing, for {@link LiveRefusal#LOCKED}; else empty
   */
  record Refused(String board, int number, LiveRefusal why, String who) implements LiveUpdate {}

  /** This client is the one editing the card now. */
  record EditGranted(String board, String card) implements LiveUpdate {}

  /** Someone else started editing a card, or nobody edits it any more ({@code who} empty). */
  record Editor(String board, String card, String who) implements LiveUpdate {}

  /** The private board sent as creation {@code number} is a live one now, saved on disk. */
  record Created(int number, String board) implements LiveUpdate {}

  /** {@code owner} invites this player to a board. */
  record Invited(
      String board, String title, UUID ownerId, String owner, LiveRole role, LiveKind kind)
      implements LiveUpdate {
    /** To a board of cards. */
    public Invited(String board, String title, UUID ownerId, String owner, LiveRole role) {
      this(board, title, ownerId, owner, role, LiveKind.BOARD);
    }
  }

  /** Who is on a board, for its owner. */
  record Members(String board, List<Member> members) implements LiveUpdate {
    public Members {
      members = List.copyOf(members);
    }
  }

  /**
   * Everyone on the board, its owner first, for everyone looking: when they open it and when who is
   * on it changes.
   */
  record Faces(String board, List<Face> faces) implements LiveUpdate {
    public Faces {
      faces = List.copyOf(faces);
    }
  }

  /** Someone opened the board, or stopped looking at it. */
  record Looking(String board, UUID player, boolean looking) implements LiveUpdate {}

  /** {@link LiveRequest.Follow} was heard. A server without it never answers. */
  record Following() implements LiveUpdate {}

  /** Something this player pinned, as it is now; or {@link Followed#GONE}. */
  record Item(ItemRef ref, Followed now) implements LiveUpdate {}

  /** The mouse of someone else looking at the board. */
  record Pointed(String board, UUID player, Pointer pointer) implements LiveUpdate {}

  /**
   * {@code who} gave this player a card, or some of its subtasks.
   *
   * @param title the board's
   * @param card the card's title
   */
  record Assigned(String board, String title, String card, UUID whoId, String who)
      implements LiveUpdate {}

  /**
   * There is a new picture in an album: for who added it, and for its other people not looking.
   *
   * @param number the request's number for who added it, 0 for the others
   * @param title the album's
   */
  record PhotoAdded(String board, int number, String title, UUID whoId, String who)
      implements LiveUpdate {}

  /** A picture of an album: its JPEG is sent along, or nothing when it cannot be had. */
  record PhotoData(String board, String photo) implements LiveUpdate {}

  /** The board (sent along) goes back to its owner, who answers once it is saved. */
  record Final(String board) implements LiveUpdate {}
}
