package com.einsteinmods.notebook.client.mixin;

import com.einsteinmods.notebook.client.NotebookClient;
import java.io.File;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Tells Notebook about each screenshot, for a chat line of its own after vanilla's ({@code
 * Screenshot#grab}, the one with a file name and a scale, which every other one calls).
 */
@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
  @ModifyVariable(
      method =
          "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;"
              + "ILjava/util/function/Consumer;)V",
      at = @At("HEAD"),
      argsOnly = true)
  private static Consumer<Component> notebook$alsoTellNotebook(
      Consumer<Component> callback, File folder, @Nullable String name) {
    if (name != null) {
      return callback; // Not the player's key: a panorama, or another mod's picture.
    }
    return NotebookClient.screenshotTaken(callback);
  }
}
