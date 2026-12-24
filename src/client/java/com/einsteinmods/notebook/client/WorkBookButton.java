package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.WorkBook;
import java.util.List;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WritableBookContent;

/**
 * The {@link WorkBook} in the game: the button of the book and quill screen that turns the book
 * into a work notebook (or back), and telling one apart. The pages are saved as vanilla saves them
 * ({@code BookEditScreen#saveChanges}, its own packet), so it works on servers without the mod.
 */
public final class WorkBookButton {
  private static final Component CONVERT = Component.translatable("notebook.workbook.convert");
  private static final Component REVERT = Component.translatable("notebook.workbook.revert");
  private static final Component NAME =
      Component.translatable("notebook.workbook").withStyle(ChatFormatting.GRAY);
  private static final Component CONVERT_HINT =
      Component.translatable("notebook.workbook.convert.hint");
  private static final Component FULL_HINT = Component.translatable("notebook.workbook.full");

  /** As wide as vanilla's two buttons above. */
  private static final int WIDTH = 200;

  private static final int HEIGHT = 20;

  /** From the top of the screen's own buttons to this one, under them. */
  private static final int ROW_STEP = 22;

  private WorkBookButton() {}

  /** {@code ScreenEvents.AFTER_INIT} listener: one {@code instanceof} for every other screen. */
  static void addTo(Minecraft minecraft, Screen screen, int width, int height) {
    if (!(screen instanceof WorkBookScreen book)) {
      return;
    }
    boolean workBook = book.notebook$isWorkBook();
    int y = book.notebook$controlsY() + ROW_STEP;
    Screens.getWidgets(screen)
        .add(
            Button.builder(
                    workBook ? REVERT : CONVERT,
                    button -> {
                      if (!workBook && !book.notebook$canConvert()) {
                        button.setTooltip(Tooltip.create(FULL_HINT));
                        return;
                      }
                      minecraft.gui.setScreen(null);
                      book.notebook$saveAs(!workBook);
                    })
                .tooltip(workBook ? null : Tooltip.create(CONVERT_HINT))
                .bounds((width - WIDTH) / 2, y, WIDTH, Math.min(HEIGHT, height - y))
                .build());
  }

  /** {@code ItemTooltipCallback} listener: names it, as its item is still a book and quill. */
  static void addName(ItemStack stack, List<Component> lines) {
    if (isWorkBook(stack)) {
      lines.add(Math.min(1, lines.size()), NAME);
    }
  }

  /** Whether {@code stack} is a work notebook; one component lookup for any other item. */
  public static boolean isWorkBook(ItemStack stack) {
    WritableBookContent content = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
    if (content == null) {
      return false;
    }
    for (Filterable<String> page : content.pages()) {
      if (page.raw().equals(WorkBook.PAGE)) {
        return true;
      }
    }
    return false;
  }
}
