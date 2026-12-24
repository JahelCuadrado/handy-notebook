package com.einsteinmods.notebook.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A live board as the world's save keeps it: who owns it, who is on it with what permission, its
 * revision and its content. Who is looking, editing or invited is not kept: that ends with the
 * server.
 */
public record StoredBoard(
    String id,
    UUID ownerId,
    String owner,
    List<LiveUpdate.Member> members,
    long revision,
    LiveContent content) {
  private static final long MAX_REVISION = 1L << 53;
  private static final String OWNER_ID = "ownerId";
  private static final String OWNER = "owner";
  private static final String MEMBERS = "members";
  private static final String REVISION = "rev";
  private static final String CONTENT = "content";

  public StoredBoard {
    members = List.copyOf(members);
  }

  public byte[] write() {
    JsonObject json = new JsonObject();
    json.addProperty(LiveJson.ID_KEY, id);
    json.addProperty(OWNER_ID, ownerId.toString());
    json.addProperty(OWNER, owner);
    JsonArray list = new JsonArray();
    for (LiveUpdate.Member member : members) {
      list.add(LiveMessages.writeMember(member));
    }
    json.add(MEMBERS, list);
    json.addProperty(REVISION, revision);
    json.add(CONTENT, LiveJson.toJson(content));
    return LiveJson.bytes(json);
  }

  /** The board, or empty when the bytes are not one (no JSON, id, owner or content). */
  public static Optional<StoredBoard> read(byte[] bytes) {
    JsonObject json;
    try {
      json = NotebookJson.parseObject(NotebookJson.utf8(bytes));
    } catch (NotebookFormatException unreadable) {
      return Optional.empty();
    }
    String id = LiveIds.clean(NotebookJson.string(json, LiveJson.ID_KEY));
    UUID ownerId = LiveJson.uuid(json, OWNER_ID);
    if (id.isEmpty() || ownerId == null || !(json.get(CONTENT) instanceof JsonObject content)) {
      return Optional.empty();
    }
    List<LiveUpdate.Member> members = new ArrayList<>();
    for (JsonElement element : NotebookJson.array(json, MEMBERS)) {
      LiveUpdate.Member member =
          element instanceof JsonObject object ? LiveMessages.member(object) : null;
      if (member != null && members.size() < NotebookLimits.MAX_LIVE_MEMBERS) {
        members.add(member);
      }
    }
    LiveContent read;
    try {
      read = LiveJson.fromJson(content);
    } catch (NotebookFormatException unreadable) {
      return Optional.empty();
    }
    return Optional.of(
        new StoredBoard(
            id,
            ownerId,
            NotebookLimits.title(NotebookJson.string(json, OWNER)),
            members,
            LiveJson.number(json, REVISION, MAX_REVISION),
            read));
  }
}
