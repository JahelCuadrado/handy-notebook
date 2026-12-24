package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A dialog of the notebook: one page of the book, in place of vanilla's blurred world (kept in the
 * plain look).
 */
abstract class PaperScreen extends Screen {
  PaperScreen(Component title) {
    super(title);
  }

  /** The world's subtitles still show, as in vanilla. */
  @Override
  public void extractBackground(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    if (!BookLook.isBook()) {
      super.extractBackground(graphics, mouseX, mouseY, partialTick);
      return;
    }
    BookLook.sheet(graphics, width, height);
    minecraft.gui.hud.extractDeferredSubtitles();
  }
}
