package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ButtonFlowTest {
  @Test
  void buttonsThatFitStayBesideTheTitle() {
    ButtonFlow flow = ButtonFlow.of(new int[] {40, 50}, 100, 300, 4, 60);
    assertEquals(1, flow.rows());
    assertArrayEquals(new int[] {206, 250}, flow.x());
    assertArrayEquals(new int[] {40, 50}, flow.width());
  }

  @Test
  void theRestGoToAnotherRowWithTheirWholeWidth() {
    ButtonFlow flow = ButtonFlow.of(new int[] {80, 50, 90}, 100, 300, 4, 60);
    assertEquals(2, flow.rows());
    assertArrayEquals(new int[] {0, 0, 1}, flow.row());
    assertArrayEquals(new int[] {166, 250, 210}, flow.x());
    assertArrayEquals(new int[] {80, 50, 90}, flow.width());
  }

  @Test
  void theTitleKeepsItsRoomWhenNoButtonFitsBesideIt() {
    ButtonFlow flow = ButtonFlow.of(new int[] {90, 400}, 0, 100, 4, 60);
    assertEquals(3, flow.rows());
    assertArrayEquals(new int[] {1, 2}, flow.row());
    assertArrayEquals(new int[] {90, 100}, flow.width(), "never wider than the row");
    assertEquals(1, ButtonFlow.of(new int[0], 0, 100, 4, 60).rows());
  }

  @Test
  void aDialogsButtonsAreEvenWhileTheirTextsFit() {
    assertArrayEquals(new int[] {148, 148}, ButtonFlow.across(new int[] {40, 120}, 300, 4));
    assertArrayEquals(new int[] {58, 138}, ButtonFlow.across(new int[] {40, 120}, 200, 4));
  }
}
