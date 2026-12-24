package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FaceFitTest {
  private static final int STRIDE = 20;
  private static final int MORE = 18;
  private static final int MAX = 6;

  private static FaceFit fit(int faces, int room) {
    return FaceFit.of(faces, room, STRIDE, MORE, MAX);
  }

  @Test
  void allAreShownWhenTheyFit() {
    assertEquals(new FaceFit(0, 0), fit(0, 100));
    assertEquals(new FaceFit(3, 0), fit(3, 60));
    assertEquals(new FaceFit(6, 0), fit(6, 500));
  }

  @Test
  void theRestAreCountedWhenTheyDoNot() {
    assertEquals(new FaceFit(2, 1), fit(3, 59));
    assertEquals(new FaceFit(6, 26), fit(32, 500), "never more than the most");
  }

  @Test
  void aNarrowWindowStillSaysSomebodyIsThere() {
    assertEquals(new FaceFit(1, 0), fit(1, 5));
    assertEquals(new FaceFit(0, 4), fit(4, 5));
    assertEquals(new FaceFit(0, 4), fit(4, -30));
  }

  @Test
  void whoIsLookingComesFirst() {
    LiveUpdate.Face alex = new LiveUpdate.Face(new UUID(0, 1), "Alex", false);
    LiveUpdate.Face bea = new LiveUpdate.Face(new UUID(0, 2), "Bea", true);
    LiveUpdate.Face carl = new LiveUpdate.Face(new UUID(0, 3), "Carl", false);
    LiveUpdate.Face dani = new LiveUpdate.Face(new UUID(0, 4), "Dani", true);
    assertEquals(
        List.of(bea, dani, alex, carl), FaceFit.lookingFirst(List.of(alex, bea, carl, dani)));
  }
}
