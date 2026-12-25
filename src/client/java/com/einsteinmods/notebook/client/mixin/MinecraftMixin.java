package com.einsteinmods.notebook.client.mixin;

import com.einsteinmods.notebook.client.NotebookClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Holding the screenshot key saves the place instead: vanilla takes the screenshot as soon as the
 * key goes down ({@code Minecraft#handleGlobalKeyPress}), before it can tell a tap from a hold.
 */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
  @Inject(
      method = "handleGlobalKeyPress",
      at =
          @At(
              value = "INVOKE",
              target = "Lnet/minecraft/client/Screenshot;grab(Lnet/minecraft/client/Minecraft;Z)V"),
      cancellable = true)
  private void notebook$waitForTheHold(
      InputConstants.Key key, boolean controlDown, CallbackInfoReturnable<Boolean> info) {
    if (NotebookClient.screenshotKeyDown((Minecraft) (Object) this, key, controlDown)) {
      info.setReturnValue(true);
    }
  }
}
