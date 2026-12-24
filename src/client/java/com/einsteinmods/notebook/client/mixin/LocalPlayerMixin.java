package com.einsteinmods.notebook.client.mixin;

import com.einsteinmods.notebook.client.NotebookClient;
import com.einsteinmods.notebook.client.WorkBookButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A work notebook opens the notebook in place of vanilla's book screen ({@code
 * LocalPlayer#openItemGui}, called when a book and quill is used); sneaking opens the book as
 * usual, to read it or turn it back.
 */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
  @Inject(method = "openItemGui", at = @At("HEAD"), cancellable = true)
  private void notebook$openNotebook(ItemStack stack, InteractionHand hand, CallbackInfo info) {
    if (!((LocalPlayer) (Object) this).isShiftKeyDown() && WorkBookButton.isWorkBook(stack)) {
      NotebookClient.openNotebook(Minecraft.getInstance(), null);
      info.cancel();
    }
  }
}
