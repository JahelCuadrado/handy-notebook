package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PointerTest {
  private static final LiveColumn TODO =
      new LiveColumn(
          "todo",
          "To do",
          List.of(
              new LiveCard("one", new Card("One", "", false)),
              new LiveCard("two", new Card("Two", "", false))));
  private static final LiveColumn DONE = new LiveColumn("done", "Done", List.of());
  private static final LiveContent CONTENT =
      new LiveContent("Base", List.of(TODO, DONE), List.of());

  private static BoardLayout layout(int[]... heights) {
    return BoardLayout.of(heights, 100, 10, 5);
  }

  private static final BoardLayout HERE = layout(new int[] {20, 30}, new int[0]);

  /** The same board where cards are drawn taller. */
  private static final BoardLayout THERE = layout(new int[] {40, 50}, new int[0]);

  private static Pointer at(int x, int y) {
    return Pointer.at(CONTENT, HERE, false, x, y);
  }

  @Test
  void itPointsAtTheSameCardOnAnotherScreen() {
    Pointer onTwo = at(30, 25 + 7);
    assertEquals(new Pointer("todo", "two", false, 30, 7), onTwo);
    assertEquals(new Pointer.Target(0, false, 30, 45 + 7), onTwo.on(CONTENT, THERE));
    Pointer low = Pointer.at(CONTENT, THERE, false, 30, 38);
    assertEquals(
        new Pointer.Target(0, false, 30, 19), low.on(CONTENT, HERE), "never past a shorter card");
  }

  @Test
  void itFollowsItsCardToAnotherColumn() {
    LiveContent moved =
        new LiveContent(
            "Base",
            List.of(
                new LiveColumn("todo", "To do", TODO.cards().subList(0, 1)),
                new LiveColumn("done", "Done", TODO.cards().subList(1, 2))),
            List.of());
    BoardLayout layout = layout(new int[] {20}, new int[] {30});
    assertEquals(new Pointer.Target(1, false, 140, 7), at(30, 32).on(moved, layout));
  }

  @Test
  void headersGapsAndEmptyPlacesCount() {
    Pointer header = Pointer.at(CONTENT, HERE, true, 115, 6);
    assertEquals(new Pointer("done", "", true, 5, 6), header);
    assertEquals(new Pointer.Target(1, true, 115, 6), header.on(CONTENT, THERE));
    assertEquals(new Pointer("todo", "two", false, 30, 0), at(30, 22), "the gap above a card");
    Pointer below = at(30, 60);
    assertEquals(new Pointer("todo", "", false, 30, 5), below);
    assertEquals(new Pointer.Target(0, false, 30, 95 + 5), below.on(CONTENT, THERE));
    assertEquals(new Pointer("todo", "one", false, 105, 3), at(105, 3), "between two columns");
  }

  @Test
  void offTheBoardIsAwayAndWhatIsGoneIsNowhere() {
    assertTrue(at(-1, 5).away());
    assertTrue(at(210, 5).away());
    assertNull(Pointer.AWAY.on(CONTENT, HERE));
    assertNull(new Pointer("todo", "gone", false, 1, 1).on(CONTENT, HERE));
    assertNull(new Pointer("gone", "", false, 1, 1).on(CONTENT, HERE));
  }

  @Test
  void itSlidesFromWhereItIsAndArrivesInTime() {
    Glide glide = new Glide(100);
    glide.place(10, 10);
    glide.moveTo(110, 10, 1000);
    assertEquals(10, glide.x(1000));
    assertEquals(60, glide.x(1050));
    assertEquals(110, glide.x(5000));
    glide.moveTo(60, 60, 1050);
    assertEquals(60, glide.x(1100), "from where it was, not from where it was going");
    assertEquals(35, glide.y(1100));
    glide.shiftY(200);
    assertEquals(235, glide.y(1100));
    assertEquals(260, glide.y(1150));
  }
}
