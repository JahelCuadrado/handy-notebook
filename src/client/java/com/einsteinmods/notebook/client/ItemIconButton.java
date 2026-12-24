package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A square button showing an item instead of a label: a paper one on the notebook's screens, a
 * vanilla one in the pause menu ({@link #forPauseMenu}), beside vanilla's icon buttons (drawn from
 * the item's model, so resource packs apply). The name is its tooltip and narration. Without an
 * item it can show a placeholder item, faded, so the button does not look empty.
 */
final class ItemIconButton extends Button {
  static final int SIZE = 20;

  /** Item sprites are 16 px: centred in the 20 px button. */
  private static final int ICON_INSET = 2;

  private final ItemStack icon;
  private final ItemStack placeholder;
  private final boolean paper;

  ItemIconButton(int x, int y, ItemStack icon, Component name, OnPress onPress) {
    this(x, y, icon, ItemStack.EMPTY, true, name, onPress);
  }

  /**
   * @param placeholder drawn faded while {@code icon} is empty ({@link ItemStack#EMPTY} for none)
   */
  ItemIconButton(
      int x, int y, ItemStack icon, ItemStack placeholder, Component name, OnPress onPress) {
    this(x, y, icon, placeholder, true, name, onPress);
  }

  private ItemIconButton(
      int x,
      int y,
      ItemStack icon,
      ItemStack placeholder,
      boolean paper,
      Component name,
      OnPress onPress) {
    super(x, y, SIZE, SIZE, name, onPress, DEFAULT_NARRATION);
    this.icon = icon;
    this.placeholder = placeholder;
    this.paper = paper;
    setTooltip(Tooltip.create(name));
  }

  /** With vanilla's button look. */
  static ItemIconButton forPauseMenu(
      int x, int y, ItemStack icon, Component name, OnPress onPress) {
    return new ItemIconButton(x, y, icon, ItemStack.EMPTY, false, name, onPress);
  }

  @Override
  protected void extractContents(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    if (paper && BookLook.isBook()) {
      PaperButton.extractPaper(graphics, this);
    } else {
      extractDefaultSprite(graphics);
    }
    int x = getX() + ICON_INSET;
    int y = getY() + ICON_INSET;
    if (!icon.isEmpty() || placeholder.isEmpty()) {
      graphics.item(icon, x, y);
      return;
    }
    graphics.item(placeholder, x, y);
    graphics.fill(
        x, y, x + SIZE - ICON_INSET * 2, y + SIZE - ICON_INSET * 2, BookLook.buttonWash());
  }
}
