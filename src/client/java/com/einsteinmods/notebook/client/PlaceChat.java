package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.Place;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.util.StringUtil;

/** Writes a place in the chat: "Fortress: 160, 62, -340 · The Nether". */
final class PlaceChat {
  /** Vanilla's longest message ({@code ChatScreen}); the server refuses a longer one. */
  private static final int MAX_MESSAGE = 256;

  private PlaceChat() {}

  /** Only this player sees it; a click copies the coordinates, as vanilla's {@code /seed} does. */
  static void toSelf(Minecraft minecraft, Place place) {
    String coordinates = place.x() + " " + place.y() + " " + place.z();
    LiveClient.tell(
        minecraft,
        Component.literal(line(place))
            .withStyle(
                style ->
                    style
                        .withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent.CopyToClipboard(coordinates))
                        .withHoverEvent(
                            new HoverEvent.ShowText(Component.translatable("chat.copy.click")))),
        true);
  }

  /**
   * As a message of the player: everyone reads it, with Notebook or without. What the server kicks
   * for in a message (a section sign, from a shared place's name) is taken out.
   */
  static void toAll(Minecraft minecraft, Place place) {
    LocalPlayer player = minecraft.player;
    if (player != null) {
      player.connection.sendChat(
          NotebookLimits.cut(StringUtil.filterText(line(place)), MAX_MESSAGE));
      LiveClient.tell(minecraft, Component.translatable("notebook.place.chat.sent"), false);
    }
  }

  private static String line(Place place) {
    return place.name() + ": " + Looks.position(place).getString();
  }
}
