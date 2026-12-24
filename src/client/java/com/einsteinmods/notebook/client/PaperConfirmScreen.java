package com.einsteinmods.notebook.client;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

/** Vanilla's yes or no question, on a page of the book, or as it is in the plain look. */
final class PaperConfirmScreen extends ConfirmScreen {
  PaperConfirmScreen(BooleanConsumer callback, Component title, Component message) {
    super(
        callback,
        BookLook.inked(title, BookLook.headingInk()),
        BookLook.inked(message, BookLook.ink()));
  }

  @Override
  protected void addButtons(LinearLayout buttons) {
    yesButton =
        buttons.addChild(
            PaperButton.builder(yesButtonComponent, button -> callback.accept(true)).build());
    noButton =
        buttons.addChild(
            PaperButton.builder(noButtonComponent, button -> callback.accept(false)).build());
  }

  @Override
  public void extractBackground(GuiGraphicsExtractor graphics) {
    if (!BookLook.isBook()) {
      super.extractBackground(graphics);
      return;
    }
    BookLook.sheet(graphics, width, height);
    minecraft.gui.hud.extractDeferredSubtitles();
  }
}
