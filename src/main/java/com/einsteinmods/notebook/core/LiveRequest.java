package com.einsteinmods.notebook.core;

import java.util.List;
import java.util.UUID;

/**
 * What a client asks the server about live boards. Sent when the player does something (their
 * mouse, a few times per second at most), never on a timer. Read by {@link LiveMessages}; the
 * server trusts none of it ({@link LiveHub}).
 */
public sealed interface LiveRequest {
  /** A guest chosen for a board and what they may do ({@link LiveRole#VIEW} or EDIT). */
  record Guest(UUID player, LiveRole role) {}

  /** "I am here": asks for the live boards this player has, and for what happened meanwhile. */
  record Hello() implements LiveRequest {}

  /** Starts looking at a board: answered with all of it, then with every change. */
  record View(String board) implements LiveRequest {}

  /** Stops looking at any board (and editing any card). */
  record Unview() implements LiveRequest {}

  /**
   * What this player has pinned to the game screen, all of it each time: from now on they are told
   * of its changes without looking at its board. Answered with {@link LiveUpdate.Following}, then
   * one {@link LiveUpdate.Item} each.
   */
  record Follow(List<ItemRef> items) implements LiveRequest {
    public Follow {
      items = List.copyOf(items);
    }
  }

  /** This player's mouse is there now, on the board they look at. Not answered. */
  record Point(Pointer pointer) implements LiveRequest {}

  /** Asks to be the one editing a card. */
  record Edit(String board, String card) implements LiveRequest {}

  /**
   * Stops editing a card (cancelled, or nothing changed). It names the card, so one sent late never
   * ends the edit of another.
   */
  record EndEdit(String board, String card) implements LiveRequest {}

  /**
   * Changes a board.
   *
   * @param number the client's own number for it, given back in the answer
   */
  record Change(String board, int number, BoardChange change) implements LiveRequest {}

  /**
   * Makes a live board of what is sent along: a private board in the format of {@link
   * SharedContent}, or a list of places or an empty album in that of {@link LiveJson}.
   *
   * @param number the client's own number for it, given back in the answer
   */
  record Create(int number, List<Guest> guests, LiveKind kind) implements LiveRequest {
    public Create {
      guests = List.copyOf(guests);
    }

    /** Of a private board. */
    public Create(int number, List<Guest> guests) {
      this(number, guests, LiveKind.BOARD);
    }
  }

  /**
   * Adds the picture sent along (a JPEG: {@link JpegSize#readable}) to an album. The player need
   * not be looking at it. Answered with {@link LiveUpdate.PhotoAdded} or a refusal.
   *
   * @param number the client's own number for it, given back in the answer
   * @param taken when, as in {@link LivePhoto}
   */
  record AddPhoto(String board, int number, long taken) implements LiveRequest {}

  /** Asks for a picture of an album: always answered with {@link LiveUpdate.PhotoData}. */
  record GetPhoto(String board, String photo) implements LiveRequest {}

  /** Asks who is on a board (its owner only). */
  record AskMembers(String board) implements LiveRequest {}

  /** Invites a player, or changes what an invited one or a member may do (owner only). */
  record SetGuest(String board, Guest guest) implements LiveRequest {}

  /** Takes a member out, or an invitation back (owner only). */
  record Remove(String board, UUID player) implements LiveRequest {}

  /** Accepts an invitation. */
  record Accept(String board) implements LiveRequest {}

  /** Leaves a board one was invited to. */
  record Leave(String board) implements LiveRequest {}

  /** Asks for a board back (owner only): answered with its last content, frozen meanwhile. */
  record Stop(String board) implements LiveRequest {}

  /** The owner's notebook has the board, saved: the server may delete it. */
  record StopDone(String board) implements LiveRequest {}

  /** The owner's notebook could not take the board: it stays shared. */
  record StopFailed(String board) implements LiveRequest {}
}
