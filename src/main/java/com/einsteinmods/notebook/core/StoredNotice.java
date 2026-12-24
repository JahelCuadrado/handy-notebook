package com.einsteinmods.notebook.core;

import com.google.gson.JsonObject;
import java.util.Optional;
import java.util.UUID;

/**
 * News for a player who was not online when a board left their list (the owner took them out, or
 * stopped sharing it), kept with the world until they come back.
 */
public record StoredNotice(UUID player, LiveUpdate.Unlisted news) {
  private static final String FOR = "for";

  public byte[] write() {
    JsonObject json = LiveMessages.toJson(news);
    json.addProperty(FOR, player.toString());
    return LiveJson.bytes(json);
  }

  public static Optional<StoredNotice> read(byte[] bytes) {
    try {
      JsonObject json = NotebookJson.parseObject(NotebookJson.utf8(bytes));
      UUID player = LiveJson.uuid(json, FOR);
      return player != null && LiveMessages.updateFrom(json) instanceof LiveUpdate.Unlisted unlisted
          ? Optional.of(new StoredNotice(player, unlisted))
          : Optional.empty();
    } catch (NotebookFormatException unreadable) {
      return Optional.empty();
    }
  }
}
