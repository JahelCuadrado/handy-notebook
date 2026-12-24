package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.BoardLayout;
import com.einsteinmods.notebook.core.Glide;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.Pointer;
import com.einsteinmods.notebook.core.ToldPointer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The mice of the others looking at the same live board, each with its name and a colour of its
 * own. What each one points at becomes a place of this screen when it is told or the board is laid
 * out again; a frame only slides them there, without allocating.
 */
final class LiveCursors {
  private static final Identifier SPRITE =
      Identifier.fromNamespaceAndPath(NotebookClient.MOD_ID, "pointer");
  private static final int WIDTH = 8;
  private static final int HEIGHT = 11;
  private static final int NAME_X = 7;
  private static final int NAME_Y = 9;
  private static final int NAME_PADDING = 1;
  private static final int NAME_BACKGROUND = 0xC0101010;

  /** Bright enough for a dark board and far from each other. */
  private static final int[] COLORS = {
    0xFFFF7070, 0xFFFFB347, 0xFFFFF06A, 0xFF8CF07A, 0xFF6AE8E0, 0xFF7FB2FF, 0xFFC79BFF, 0xFFFF9BD8
  };

  private static final class Cursor {
    private final UUID player;
    private final int color;
    private final Glide glide = new Glide(ToldPointer.MILLIS);
    private String name;
    private FormattedCharSequence label;
    private Pointer pointer = Pointer.AWAY;

    /** Where it is on this screen, or null when nowhere. */
    private Pointer.@Nullable Target target;

    private Cursor(UUID player, String name) {
      this.player = player;
      this.name = name;
      this.label = Component.literal(name).getVisualOrderText();
      this.color = COLORS[Math.floorMod(player.hashCode(), COLORS.length)];
    }
  }

  private final List<Cursor> cursors = new ArrayList<>();

  // The board as last laid out; the scrolls are the board view's own, always current.
  private @Nullable LiveContent content;
  private BoardLayout layout = BoardLayout.of(new int[0][], 1, 0, 0);
  private int[] scrolls = new int[0];

  /** Another board is looked at, or none. */
  void clear() {
    cursors.clear();
    content = null;
  }

  /** Who is on the board: whoever stopped looking has no mouse on it. */
  void people(List<LiveUpdate.Face> faces) {
    cursors.removeIf(cursor -> !looking(faces, cursor.player));
    for (LiveUpdate.Face face : faces) {
      if (!face.looking()) {
        continue;
      }
      Cursor cursor = cursor(face.player());
      if (cursor == null) {
        cursors.add(new Cursor(face.player(), face.name()));
      } else if (!cursor.name.equals(face.name())) {
        cursor.name = face.name();
        cursor.label = Component.literal(face.name()).getVisualOrderText();
      }
    }
  }

  private static boolean looking(List<LiveUpdate.Face> faces, UUID player) {
    for (LiveUpdate.Face face : faces) {
      if (face.player().equals(player)) {
        return face.looking();
      }
    }
    return false;
  }

  private @Nullable Cursor cursor(UUID player) {
    for (Cursor cursor : cursors) {
      if (cursor.player.equals(player)) {
        return cursor;
      }
    }
    return null;
  }

  /** Someone's mouse moved; ignored for anyone not looking. */
  void moved(UUID player, Pointer pointer) {
    Cursor cursor = cursor(player);
    if (cursor == null) {
      return;
    }
    cursor.pointer = pointer;
    Pointer.Target before = cursor.target;
    Pointer.Target next = resolve(pointer);
    cursor.target = next;
    if (next == null) {
      return;
    }
    if (before == null) {
      cursor.glide.place(next.x(), next.y());
      return;
    }
    // Columns scroll apart: it slides on from where it is seen.
    cursor.glide.shiftY(origin(before) - origin(next));
    cursor.glide.moveTo(next.x(), next.y(), Util.getMillis());
  }

  private Pointer.@Nullable Target resolve(Pointer pointer) {
    LiveContent shown = content;
    return shown == null ? null : pointer.on(shown, layout);
  }

  /** Where a target's y is counted from, on the screen, below the top of the columns. */
  private int origin(Pointer.Target target) {
    return target.header() ? 0 : BoardView.HEADER_HEIGHT - scrolls[target.column()];
  }

  /**
   * The board was laid out again: everything it holds may have moved.
   *
   * @param scrolls each column's scroll, read on every frame
   */
  void layOut(LiveContent content, BoardLayout layout, int[] scrolls) {
    this.content = content;
    this.layout = layout;
    this.scrolls = scrolls;
    for (Cursor cursor : cursors) {
      Pointer.Target target = resolve(cursor.pointer);
      if (target != null && !target.equals(cursor.target)) {
        cursor.glide.place(target.x(), target.y());
      }
      cursor.target = target;
    }
  }

  /**
   * Draws those in view.
   *
   * @param contentLeft where content x 0 is on the screen
   * @param top the top of the columns' headers
   * @param listBottom the bottom of the cards' area
   */
  void extract(
      GuiGraphicsExtractor graphics,
      Font font,
      int contentLeft,
      int left,
      int top,
      int right,
      int listBottom) {
    if (cursors.isEmpty()) {
      return;
    }
    long now = Util.getMillis();
    int listTop = top + BoardView.HEADER_HEIGHT;
    graphics.nextStratum();
    graphics.enableScissor(left, top, right, listBottom);
    for (int index = 0; index < cursors.size(); index++) {
      Cursor cursor = cursors.get(index);
      Pointer.Target target = cursor.target;
      if (target == null) {
        continue;
      }
      int x = contentLeft + (int) Math.round(cursor.glide.x(now));
      int y = top + origin(target) + (int) Math.round(cursor.glide.y(now));
      if (x < left || x >= right || y < (target.header() ? top : listTop) || y >= listBottom) {
        continue;
      }
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SPRITE, x, y, WIDTH, HEIGHT, cursor.color);
      int nameX = x + NAME_X;
      int nameY = y + NAME_Y;
      graphics.fill(
          nameX - NAME_PADDING,
          nameY - NAME_PADDING,
          nameX + font.width(cursor.label) + NAME_PADDING,
          nameY + font.lineHeight,
          NAME_BACKGROUND);
      graphics.text(font, cursor.label, nameX, nameY, cursor.color, false);
    }
    graphics.disableScissor();
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hook.

  /** The GUI point a player's mouse is sliding to, or null when it is nowhere on the board. */
  int @Nullable [] point(UUID player, int contentLeft, int top) {
    Cursor cursor = cursor(player);
    Pointer.Target target = cursor == null ? null : cursor.target;
    return target == null
        ? null
        : new int[] {contentLeft + target.x(), top + origin(target) + target.y()};
  }
}
