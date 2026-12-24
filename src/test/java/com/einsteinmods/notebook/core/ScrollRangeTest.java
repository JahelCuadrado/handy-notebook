package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ScrollRangeTest {
  @Test
  void clampsToTheOverflow() {
    assertEquals(0, ScrollRange.clamp(-5, 100, 50));
    assertEquals(50, ScrollRange.clamp(80, 100, 50));
    assertEquals(0, ScrollRange.clamp(30, 40, 50));
  }

  @Test
  void aDiagonalSwipeKeepsBothParts() {
    assertEquals(0.3, ScrollRange.horizontal(0.3, -2.0, false));
    assertEquals(-2.0, ScrollRange.vertical(0.3, -2.0, false));
    assertEquals(0.3, ScrollRange.horizontal(0.3, -2.0, true));
    assertEquals(-2.0, ScrollRange.vertical(0.3, -2.0, true));
  }

  @Test
  void shiftTurnsAPlainWheelSideways() {
    assertEquals(-1.0, ScrollRange.horizontal(0, -1.0, true));
    assertEquals(0.0, ScrollRange.vertical(0, -1.0, true));
    assertEquals(0.0, ScrollRange.horizontal(0, -1.0, false));
    assertEquals(-1.0, ScrollRange.vertical(0, -1.0, false));
  }
}
