package com.einsteinmods.notebook.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

/**
 * Keys a read-only form lets through to its text boxes: moving around and copying. Everything else
 * (typing, deleting, pasting, cutting, Enter) is held back, as vanilla's multi-line box has no
 * read-only mode of its own.
 */
final class ReadOnlyInput {
  private ReadOnlyInput() {}

  static boolean onlyReads(KeyEvent event) {
    int key = event.key();
    return event.isEscape()
        || event.isCycleFocus()
        || event.isLeft()
        || event.isRight()
        || event.isUp()
        || event.isDown()
        || event.isSelectAll()
        || event.isCopy()
        || key == InputConstants.KEY_HOME
        || key == InputConstants.KEY_END
        || key == InputConstants.KEY_PAGEUP
        || key == InputConstants.KEY_PAGEDOWN;
  }
}
