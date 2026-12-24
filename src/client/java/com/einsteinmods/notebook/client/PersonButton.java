package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A small button with the face of who a subtask is given to, or a faded figure. */
final class PersonButton extends Button {
  private static final int FACE = 8;

  private final Team.@Nullable Person person;

  PersonButton(
      int x,
      int y,
      int width,
      int height,
      Team.@Nullable Person person,
      Component name,
      OnPress onPress) {
    super(x, y, width, height, name, onPress, DEFAULT_NARRATION);
    this.person = person;
    setTooltip(Tooltip.create(name));
  }

  @Override
  protected void extractContents(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    if (BookLook.isBook()) {
      PaperButton.extractPaper(graphics, this);
    } else {
      extractDefaultSprite(graphics);
    }
    int x = getX() + (getWidth() - FACE) / 2;
    int y = getY() + (getHeight() - FACE) / 2;
    if (person != null) {
      person.extractFace(graphics, x, y, FACE);
      return;
    }
    int ink = active ? BookLook.fadedInk() : BookLook.disabledInk();
    graphics.fill(x + 2, y, x + FACE - 2, y + FACE / 2, ink);
    graphics.fill(x, y + FACE / 2 + 1, x + FACE, y + FACE, ink);
  }
}
