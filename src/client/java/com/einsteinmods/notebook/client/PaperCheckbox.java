package com.einsteinmods.notebook.client;

import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** A box to tick on paper, with its label at the right: vanilla's {@code Checkbox} in ink. */
public final class PaperCheckbox extends AbstractButton {
  /** Even, as the rows it goes in are: it sits in their middle. */
  static final int SIZE = 18;

  private static final int LABEL_GAP = 4;
  private static final int MARK_INSET = 4;

  private final Font font;

  /** Laid out once: drawing a string lays it out again every frame. */
  private final FormattedCharSequence label;

  private final Consumer<Boolean> onChange;
  private boolean ticked;

  /**
   * @param maxWidth the most it takes with its label, which is cut to fit
   */
  PaperCheckbox(
      Font font,
      int x,
      int y,
      int maxWidth,
      Component message,
      boolean ticked,
      Consumer<Boolean> onChange) {
    String shown = Toolbar.cut(font, message.getString(), maxWidth - SIZE - LABEL_GAP);
    super(x, y, shown.isEmpty() ? SIZE : SIZE + LABEL_GAP + font.width(shown), SIZE, message);
    this.font = font;
    this.label = Component.literal(shown).getVisualOrderText();
    this.ticked = ticked;
    this.onChange = onChange;
  }

  @Override
  public void onPress(InputWithModifiers input) {
    ticked = !ticked;
    onChange.accept(ticked);
  }

  @Override
  protected void extractContents(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    int x = getX();
    int y = getY();
    BookLook.field(graphics, x, y, x + SIZE, y + SIZE, active && isHoveredOrFocused());
    if (ticked) {
      graphics.fill(
          x + MARK_INSET,
          y + MARK_INSET,
          x + SIZE - MARK_INSET,
          y + SIZE - MARK_INSET,
          active ? BookLook.greenInk() : BookLook.disabledInk());
    }
    if (getWidth() == SIZE) {
      return;
    }
    int ink = active ? BookLook.ink() : BookLook.disabledInk();
    int textY = y + (SIZE - font.lineHeight) / 2 + 1;
    graphics.text(font, label, x + SIZE + LABEL_GAP, textY, ink, false);
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput output) {
    output.add(NarratedElementType.TITLE, createNarrationMessage());
    if (active) {
      String how = isFocused() ? "focused." : "hovered.";
      output.add(
          NarratedElementType.USAGE,
          Component.translatable(
              "narration.checkbox.usage." + how + (ticked ? "uncheck" : "check")));
    }
  }
}
