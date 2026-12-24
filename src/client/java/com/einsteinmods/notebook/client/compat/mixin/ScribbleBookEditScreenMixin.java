package com.einsteinmods.notebook.client.compat.mixin;

import com.einsteinmods.notebook.client.WorkBookScreen;
import com.einsteinmods.notebook.core.WorkBook;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The same as {@code BookEditScreenMixin} for the screen the mod Scribble (2.1.0) opens in place of
 * vanilla's. Named by text and in an optional config: without Scribble it is never applied, and a
 * Scribble that no longer matches only loses the button.
 */
@Pseudo
@Mixin(targets = "me.chrr.scribble.screen.ScribbleBookEditScreen")
abstract class ScribbleBookEditScreenMixin implements WorkBookScreen {
  /** Scribble's own styled text: only taken out here, never made. */
  @Shadow @Final private List<?> pages;

  @Unique private boolean notebook$workBook;

  @Unique private int notebook$controlsY;

  @Shadow
  private List<String> getPagesAsStrings(boolean withoutEmptyEnd) {
    throw new AssertionError();
  }

  @Shadow
  protected abstract void insertEmptyPageAt(int index);

  @Shadow
  private void saveChanges() {}

  @Inject(method = "<init>", at = @At("TAIL"))
  private void notebook$hidePage(CallbackInfo info) {
    List<String> written = getPagesAsStrings(false);
    notebook$workBook = WorkBook.isWorkBook(written);
    if (!notebook$workBook) {
      return;
    }
    for (int index = written.size() - 1; index >= 0; index--) {
      if (written.get(index).equals(WorkBook.PAGE)) {
        pages.remove(index);
      }
    }
    if (pages.isEmpty()) {
      insertEmptyPageAt(0);
    }
  }

  /** Called whenever the screen is laid out, before the button is added. */
  @Inject(method = "initMenuControls", at = @At("HEAD"))
  private void notebook$keepControlsY(int y, CallbackInfo info) {
    notebook$controlsY = y;
  }

  /** A book loaded from a file may have no room left: its text is kept before the mark. */
  @ModifyExpressionValue(
      method = "saveChanges",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lme/chrr/scribble/screen/ScribbleBookEditScreen;getPagesAsStrings(Z)Ljava/util/List;"))
  private List<String> notebook$restorePage(List<String> written) {
    return notebook$workBook && WorkBook.canConvert(written) ? WorkBook.convert(written) : written;
  }

  @ModifyReturnValue(method = "canInsertPages", at = @At("RETURN"))
  private boolean notebook$keepRoom(boolean canInsert) {
    return canInsert && !(notebook$workBook && pages.size() >= WorkBook.MAX_PAGES - 1);
  }

  @Override
  public boolean notebook$isWorkBook() {
    return notebook$workBook;
  }

  @Override
  public boolean notebook$canConvert() {
    return WorkBook.canConvert(getPagesAsStrings(true));
  }

  @Override
  public void notebook$saveAs(boolean workBook) {
    notebook$workBook = workBook;
    saveChanges();
  }

  @Override
  public int notebook$controlsY() {
    return notebook$controlsY;
  }
}
