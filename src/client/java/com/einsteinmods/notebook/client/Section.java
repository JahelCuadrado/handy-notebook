package com.einsteinmods.notebook.client;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The notebook's sections, listed in its sidebar. */
enum Section {
  BOARDS("boards", new ItemStack(Items.WRITABLE_BOOK)),
  NOTES("notes", new ItemStack(Items.PAPER)),
  PLACES("places", new ItemStack(Items.COMPASS)),
  PHOTOS("photos", new ItemStack(Items.PAINTING));

  private final Component name;
  private final ItemStack icon;

  Section(String id, ItemStack icon) {
    this.name = Component.translatable("notebook.section." + id);
    this.icon = icon;
  }

  Component displayName() {
    return name;
  }

  ItemStack icon() {
    return icon;
  }
}
