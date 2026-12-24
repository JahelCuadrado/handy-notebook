package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * A text box written in ink on a strip of paper. Vanilla draws its black box only when {@link
 * #isBordered}, but places the text by the field behind it: saying no here keeps the text where a
 * bordered box has it. In the plain look it is vanilla's box.
 */
final class PaperField extends EditBox {
  /** What vanilla keeps for the border at both sides ({@code EditBox#getInnerWidth}). */
  private static final int BORDER_ROOM = 8;

  PaperField(Font font, int x, int y, int width, int height, Component narration) {
    super(font, x, y, width, height, narration);
    if (!BookLook.isBook()) {
      return;
    }
    setTextColor(BookLook.ink());
    setTextColorUneditable(BookLook.fadedInk());
    setTextShadow(false);
  }

  @Override
  public boolean isBordered() {
    return !BookLook.isBook();
  }

  @Override
  public int getInnerWidth() {
    return width - BORDER_ROOM;
  }

  @Override
  public void setHint(Component hint) {
    super.setHint(BookLook.inked(hint, BookLook.fadedInk()));
  }

  @Override
  public void extractWidgetRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    if (isVisible() && BookLook.isBook()) {
      BookLook.field(graphics, getX(), getY(), getRight(), getBottom(), isFocused());
    }
    super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
  }
}
