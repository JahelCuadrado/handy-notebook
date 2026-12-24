package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A button that looks like a paper label, for the notebook's pages (vanilla's own in the plain
 * look). Made with {@link #builder}, used like {@link Button#builder}. Everything but the drawing
 * is vanilla's; a label too long for the button scrolls as vanilla's does. The inked labels are
 * made when the message changes, not per frame.
 */
final class PaperButton extends Button {
  private static final int LABEL_MARGIN = 2;

  private Component label;
  private Component disabledLabel;

  private PaperButton(int x, int y, int width, int height, Component message, OnPress onPress) {
    super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    label = BookLook.inked(message, BookLook.ink());
    disabledLabel = BookLook.inked(message, BookLook.disabledInk());
  }

  /** Hides {@link Button#builder}: the same calls make a paper button. */
  public static Button.Builder builder(Component message, OnPress onPress) {
    return new PaperBuilder(message, onPress);
  }

  @Override
  public void setMessage(Component message) {
    super.setMessage(message);
    label = BookLook.inked(message, BookLook.ink());
    disabledLabel = BookLook.inked(message, BookLook.disabledInk());
  }

  /** The label's paper, as this button is now. */
  static void extractPaper(GuiGraphicsExtractor graphics, Button button) {
    graphics.blitSprite(
        RenderPipelines.GUI_TEXTURED,
        BookLook.buttonPaper().get(button.active, button.isHoveredOrFocused()),
        button.getX(),
        button.getY(),
        button.getWidth(),
        button.getHeight());
  }

  @Override
  protected void extractContents(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    if (!BookLook.isBook()) {
      extractDefaultSprite(graphics);
      extractDefaultLabel(
          graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
      return;
    }
    extractPaper(graphics, this);
    extractScrollingStringOverContents(
        graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE),
        active ? label : disabledLabel,
        LABEL_MARGIN);
  }

  /** Vanilla's builder, making a paper button. */
  private static final class PaperBuilder extends Button.Builder {
    private final Component message;
    private final OnPress onPress;
    private @Nullable Tooltip tooltip;

    private PaperBuilder(Component message, OnPress onPress) {
      super(message, onPress);
      this.message = message;
      this.onPress = onPress;
    }

    @Override
    public Button.Builder tooltip(@Nullable Tooltip value) {
      tooltip = value;
      return super.tooltip(value);
    }

    @Override
    public Button build() {
      // Vanilla's builder keeps the bounds to itself: they are read from the button it makes.
      Button at = super.build();
      Button button =
          new PaperButton(at.getX(), at.getY(), at.getWidth(), at.getHeight(), message, onPress);
      button.setTooltip(tooltip);
      return button;
    }
  }
}
