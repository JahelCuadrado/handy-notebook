package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PhotoFitTest {
  @Test
  void showsTheWholePictureInside() {
    assertEquals(new PhotoFit(0, 0, 1920, 1080, 800, 450), PhotoFit.inside(1920, 1080, 800, 600));
    assertEquals(new PhotoFit(0, 0, 100, 50, 100, 50), PhotoFit.inside(100, 50, 800, 600));
    assertEquals(new PhotoFit(0, 0, 9000, 1, 90, 1), PhotoFit.inside(9000, 1, 90, 90));
  }

  @Test
  void cutsTheSidesOrTheTopToFill() {
    assertEquals(new PhotoFit(420, 0, 1080, 1080, 90, 90), PhotoFit.filling(1920, 1080, 90, 90));
    assertEquals(new PhotoFit(0, 219, 1000, 562, 160, 90), PhotoFit.filling(1000, 1000, 160, 90));
  }
}
