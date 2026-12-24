package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.FaceFit;
import com.einsteinmods.notebook.core.LiveUpdate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * The faces of the others on a live board, right-aligned in its top bar: in a green frame whoever
 * is looking at it now, darkened whoever is not, and "+N" for those that do not fit. The pointer
 * over one tells its name.
 *
 * <p>Laid out when the board's news or the window change; a frame draws at most {@link #MAX_FACES}
 * faces from arrays.
 */
final class FaceRow {
  private static final int MAX_FACES = 6;

  /** Twice a skin's 8 pixels, so it is sharp at every GUI scale. */
  private static final int FACE_SIZE = 16;

  private static final int FRAME = 1;
  private static final int BOX = FACE_SIZE + FRAME * 2;
  private static final int GAP = 2;
  private static final int STRIDE = BOX + GAP;

  /** Room for "+32". */
  private static final int MORE_WIDTH = 18;

  /** Names in the "+N" tooltip; it must fit the smallest window. */
  private static final int MAX_NAMES = 12;

  private static final int LOOKING_TINT = 0xFFFFFFFF;
  private static final int AWAY_TINT = 0xFF606060;
  private static final int NONE = -1;

  private final Font font;
  private final int top;

  private List<Supplier<PlayerSkin>> skins = List.of();
  private boolean[] looking = new boolean[0];

  /** Per face its tooltip, then the one of "+N" when there is one. */
  private List<List<FormattedCharSequence>> tooltips = List.of();

  private FormattedCharSequence more = FormattedCharSequence.EMPTY;
  private int left;
  private int width;

  FaceRow(Font font, int top) {
    this.font = font;
    this.top = top;
  }

  /** Lays the faces out to end at {@code right}, in {@code room} at most if they can. */
  void layOut(List<LiveUpdate.Face> people, LiveClient live, int right, int room) {
    List<LiveUpdate.Face> faces = FaceFit.lookingFirst(people);
    FaceFit fit = FaceFit.of(faces.size(), room, STRIDE, MORE_WIDTH, MAX_FACES);
    List<Supplier<PlayerSkin>> nextSkins = new ArrayList<>(fit.shown());
    List<List<FormattedCharSequence>> nextTooltips = new ArrayList<>(fit.shown() + 1);
    looking = new boolean[fit.shown()];
    for (int index = 0; index < fit.shown(); index++) {
      LiveUpdate.Face face = faces.get(index);
      nextSkins.add(live.skin(face.player()));
      looking[index] = face.looking();
      nextTooltips.add(List.of(describe(face)));
    }
    more = FormattedCharSequence.EMPTY;
    width = fit.shown() * STRIDE;
    if (fit.more() > 0) {
      more = Component.literal("+" + fit.more()).getVisualOrderText();
      width += MORE_WIDTH;
      List<FormattedCharSequence> names = new ArrayList<>();
      int end = Math.min(faces.size(), fit.shown() + MAX_NAMES);
      for (int index = fit.shown(); index < end; index++) {
        names.add(describe(faces.get(index)));
      }
      if (end < faces.size()) {
        names.add(Component.literal("+" + (faces.size() - end)).getVisualOrderText());
      }
      nextTooltips.add(List.copyOf(names));
    }
    skins = nextSkins;
    tooltips = nextTooltips;
    left = right - width;
  }

  private static FormattedCharSequence describe(LiveUpdate.Face face) {
    return Component.translatable(
            face.looking() ? "notebook.live.face.looking" : "notebook.live.face.away", face.name())
        .getVisualOrderText();
  }

  /** The width taken, 0 without faces. */
  int width() {
    return width;
  }

  /**
   * @param hover whether the pointer shows names (not while something is dragged)
   */
  void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hover) {
    if (width == 0) {
      return;
    }
    for (int index = 0; index < looking.length; index++) {
      int x = left + index * STRIDE;
      if (looking[index]) {
        graphics.outline(x, top, BOX, BOX, BookLook.greenInk());
      }
      PlayerFaceExtractor.extractRenderState(
          graphics,
          skins.get(index).get(),
          x + FRAME,
          top + FRAME,
          FACE_SIZE,
          looking[index] ? LOOKING_TINT : AWAY_TINT);
    }
    if (tooltips.size() > looking.length) {
      graphics.text(
          font,
          more,
          left + looking.length * STRIDE,
          top + (BOX - font.lineHeight) / 2 + 1,
          BookLook.ink(),
          false);
    }
    int hovered = hover ? at(mouseX, mouseY) : NONE;
    if (hovered != NONE) {
      graphics.setTooltipForNextFrame(font, tooltips.get(hovered), mouseX, mouseY);
    }
  }

  /** The face, or "+N" (after the last face), at a GUI point, or -1. */
  private int at(int x, int y) {
    if (x < left || x >= left + width || y < top || y >= top + BOX) {
      return NONE;
    }
    int index = Math.min((x - left) / STRIDE, looking.length);
    return index < tooltips.size() ? index : NONE;
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** What every tooltip says, the one of "+N" last. */
  List<List<String>> texts() {
    return tooltips.stream()
        .map(lines -> lines.stream().map(NotebookScreen::plain).toList())
        .toList();
  }

  /** GUI position of the middle of a face. */
  int[] centre(int face) {
    return new int[] {left + face * STRIDE + BOX / 2, top + BOX / 2};
  }
}
