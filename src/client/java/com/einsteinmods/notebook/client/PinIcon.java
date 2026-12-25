package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The pin on a card, note or place of the notebook: one click pins it to the game screen ({@link
 * Pins}) or takes it off, at once and without opening it. Shown on what the mouse is over, and
 * always on what is pinned. Draws only: two sprites, nothing kept or made per frame.
 */
final class PinIcon {
  /** The side of what a click takes; the sprite is centred in it. */
  static final int SIZE = 11;

  private static final int SPRITE = 9;
  private static final Component ADD = Component.translatable("notebook.pin.add");
  private static final Component REMOVE = Component.translatable("notebook.pin.remove");
  private static final Identifier PINNED = sprite("pinned");
  private static final Identifier LOOSE = sprite("unpinned");
  private static final Identifier LOOSE_DARK = sprite("dark/unpinned");

  private PinIcon() {}

  private static Identifier sprite(String name) {
    return Identifier.fromNamespaceAndPath(NotebookClient.MOD_ID, name);
  }

  static boolean at(int left, int top, double x, double y) {
    return x >= left && x < left + SIZE && y >= top && y < top + SIZE;
  }

  /** On something pinned the mouse is not over: the pin alone. */
  static void extract(GuiGraphicsExtractor graphics, int left, int top) {
    blit(graphics, PINNED, left, top);
  }

  /** On what the mouse is over, pinned or not. */
  static void extractHovered(
      GuiGraphicsExtractor graphics,
      Font font,
      int left,
      int top,
      boolean pinned,
      int mouseX,
      int mouseY) {
    blit(graphics, pinned ? PINNED : BookLook.dark() ? LOOSE_DARK : LOOSE, left, top);
    if (at(left, top, mouseX, mouseY)) {
      graphics.setTooltipForNextFrame(font, pinned ? REMOVE : ADD, mouseX, mouseY);
    }
  }

  private static void blit(GuiGraphicsExtractor graphics, Identifier sprite, int left, int top) {
    int inset = (SIZE - SPRITE) / 2;
    graphics.blitSprite(
        RenderPipelines.GUI_TEXTURED, sprite, left + inset, top + inset, SPRITE, SPRITE);
  }
}
