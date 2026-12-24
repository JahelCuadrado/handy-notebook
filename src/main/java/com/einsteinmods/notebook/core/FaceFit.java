package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Which faces fit in the little room a live board's top bar has.
 *
 * @param shown how many faces are drawn
 * @param more how many are left for the "+N" after them, 0 for no "+N"
 */
public record FaceFit(int shown, int more) {
  /**
   * @param faces how many there are
   * @param room the width there is
   * @param stride the width of a face with the gap to the next one
   * @param moreWidth the width of the "+N"
   * @param max the most faces drawn, however much room there is
   */
  public static FaceFit of(int faces, int room, int stride, int moreWidth, int max) {
    // One face alone is always drawn: "+1" would say less in the same room.
    if (faces <= 1 || (faces <= max && faces * stride <= room)) {
      return new FaceFit(faces, 0);
    }
    int shown = Math.clamp((room - moreWidth) / stride, 0, Math.min(max, faces - 1));
    return new FaceFit(shown, faces - shown);
  }

  /** Whoever is looking first, else in the order given: the ones left out are the ones away. */
  public static List<LiveUpdate.Face> lookingFirst(List<LiveUpdate.Face> faces) {
    List<LiveUpdate.Face> sorted = new ArrayList<>(faces.size());
    for (LiveUpdate.Face face : faces) {
      if (face.looking()) {
        sorted.add(face);
      }
    }
    for (LiveUpdate.Face face : faces) {
      if (!face.looking()) {
        sorted.add(face);
      }
    }
    return sorted;
  }
}
