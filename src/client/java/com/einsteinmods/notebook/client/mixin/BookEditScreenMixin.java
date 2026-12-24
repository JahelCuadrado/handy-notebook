package com.einsteinmods.notebook.client.mixin;

import com.einsteinmods.notebook.client.WorkBookScreen;
import com.einsteinmods.notebook.core.WorkBook;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla's book and quill screen shows a work notebook without its own page, which typing would
 * spoil: it is taken out when the screen is made and put back by {@code
 * BookEditScreen#saveChanges}. {@code BookEditScreen#appendPageToBook} leaves room for it.
 */
@Mixin(BookEditScreen.class)
abstract class BookEditScreenMixin implements WorkBookScreen {
  /** {@code BookEditScreen#menuControlsTop}: the same in any window. */
  @Unique private static final int MENU_CONTROLS_Y = 196;

  /** Shared with the sign screen: changed in place, never replaced. */
  @Shadow @Final private List<String> pages;

  @Unique private boolean notebook$workBook;

  @Shadow
  private void saveChanges() {}

  @Inject(method = "<init>", at = @At("TAIL"))
  private void notebook$hidePage(CallbackInfo info) {
    notebook$workBook = WorkBook.isWorkBook(pages);
    if (notebook$workBook) {
      notebook$replacePages(WorkBook.revert(pages));
      if (pages.isEmpty()) {
        pages.add("");
      }
    }
  }

  @Inject(method = "saveChanges", at = @At("HEAD"))
  private void notebook$restorePage(CallbackInfo info) {
    if (notebook$workBook) {
      notebook$replacePages(WorkBook.convert(pages));
    }
  }

  @Inject(method = "appendPageToBook", at = @At("HEAD"), cancellable = true)
  private void notebook$keepRoom(CallbackInfo info) {
    if (notebook$workBook && pages.size() >= WorkBook.MAX_PAGES - 1) {
      info.cancel();
    }
  }

  @Unique
  private void notebook$replacePages(List<String> replacement) {
    pages.clear();
    pages.addAll(replacement);
  }

  @Override
  public boolean notebook$isWorkBook() {
    return notebook$workBook;
  }

  @Override
  public boolean notebook$canConvert() {
    return WorkBook.canConvert(pages);
  }

  @Override
  public void notebook$saveAs(boolean workBook) {
    notebook$workBook = workBook;
    saveChanges();
  }

  @Override
  public int notebook$controlsY() {
    return MENU_CONTROLS_Y;
  }
}
