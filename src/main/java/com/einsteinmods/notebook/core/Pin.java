package com.einsteinmods.notebook.core;

import java.util.List;

/**
 * Where a card, note or place pinned to the game screen sits: how much of the room left around it
 * is at its left and above it, from 0 (against the left or top edge) to {@link #SPAN} (against the
 * right or bottom one). So it stays whole on screen at any window size or GUI scale. Having a pin
 * is what makes it pinned; it is kept only in the player's own notebook file.
 *
 * @param paper whether the world shows through it
 */
public record Pin(int x, int y, PinPaper paper) {
  public static final int SPAN = 10_000;

  /** Most things pinned at once, together. */
  public static final int MAX = 5;

  /** Where new pins go, in this order: clear of the hotbar, the chat and the crosshair. */
  private static final List<Pin> SPOTS =
      List.of(
          new Pin(0, 0),
          new Pin(0, SPAN / 2),
          new Pin(SPAN, SPAN / 4),
          new Pin(SPAN, SPAN * 3 / 4),
          new Pin(SPAN / 4, 0));

  public Pin {
    x = Math.clamp(x, 0, SPAN);
    y = Math.clamp(y, 0, SPAN);
  }

  public Pin(int x, int y) {
    this(x, y, PinPaper.DEFAULT);
  }

  public Pin withPaper(PinPaper next) {
    return new Pin(x, y, next);
  }

  /** The first of the usual spots that is free. */
  public static Pin next(List<Pin> taken) {
    for (Pin spot : SPOTS) {
      if (taken.stream().noneMatch(pin -> pin.x == spot.x && pin.y == spot.y)) {
        return spot;
      }
    }
    return SPOTS.getFirst();
  }

  /**
   * The pin of something dropped at {@code left, top}.
   *
   * @param roomX the screen's width without the thing's own
   * @param roomY the same, for its height
   */
  public static Pin at(int left, int top, int roomX, int roomY) {
    return new Pin(share(left, roomX), share(top, roomY));
  }

  private static int share(int position, int room) {
    return room <= 0 ? 0 : Math.round((float) Math.clamp(position, 0, room) * SPAN / room);
  }

  public int left(int roomX) {
    return position(x, roomX);
  }

  public int top(int roomY) {
    return position(y, roomY);
  }

  private static int position(int share, int room) {
    return room <= 0 ? 0 : Math.round((float) share * room / SPAN);
  }
}
