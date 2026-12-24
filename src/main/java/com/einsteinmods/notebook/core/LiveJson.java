package com.einsteinmods.notebook.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A live board's content as compact JSON, on the wire and in the world's save: the notebook file's
 * cards and places ({@link NotebookJson}, same whitelist and limits) plus the ids of columns and
 * cards.
 *
 * <pre>{@code
 * {"title": "…", "icon": "minecraft:chest", "columns": [{"id": "<id>", "title": "…", "cards": [{"id": "<id>", "title": "…",
 *   …the card's fields}]}], "places": [{…}]}
 * }</pre>
 *
 * <p>A card also has who it is given to ({@code "people": ["<uuid>"]}, and {@code "person"} in a
 * subtask), which the notebook file never has.
 *
 * <p>A list of places also says {@code "kind": "places"}; a board says no kind. An album is {@code
 * "kind": "photos"} with {@code "photos": [{"id": "<id>", "by": "<uuid>", "name": "…", "taken":
 * <milliseconds>}]}.
 *
 * <p>A missing, unreadable or repeated id gets a new one, so nothing is lost over an id.
 */
public final class LiveJson {
  static final String ID_KEY = "id";
  static final String TITLE_KEY = "title";
  private static final String KIND_KEY = "kind";
  private static final String COLUMNS_KEY = "columns";
  private static final String CARDS_KEY = "cards";
  private static final String PLACES_KEY = "places";
  private static final String PHOTOS_KEY = "photos";
  private static final String AUTHOR_ID_KEY = "by";
  private static final String AUTHOR_KEY = "name";
  private static final String TAKEN_KEY = "taken";
  private static final String PEOPLE_KEY = "people";
  private static final String PERSON_KEY = "person";

  private LiveJson() {}

  public static byte[] write(LiveContent content) {
    return bytes(toJson(content));
  }

  static byte[] bytes(JsonObject json) {
    return NotebookJson.compact(json).getBytes(StandardCharsets.UTF_8);
  }

  static JsonObject toJson(LiveContent content) {
    JsonObject root = new JsonObject();
    if (content.kind() != LiveKind.BOARD) {
      root.addProperty(KIND_KEY, content.kind().id());
    }
    root.addProperty(TITLE_KEY, content.title());
    NotebookJson.writeIcon(root, content.icon());
    JsonArray columns = new JsonArray();
    for (LiveColumn column : content.columns()) {
      JsonObject columnJson = new JsonObject();
      columnJson.addProperty(ID_KEY, column.id());
      columnJson.addProperty(TITLE_KEY, column.title());
      JsonArray cards = new JsonArray();
      for (LiveCard card : column.cards()) {
        JsonObject cardJson = writeCard(card.card());
        cardJson.addProperty(ID_KEY, card.id());
        cards.add(cardJson);
      }
      columnJson.add(CARDS_KEY, cards);
      columns.add(columnJson);
    }
    root.add(COLUMNS_KEY, columns);
    JsonArray places = new JsonArray();
    for (Place place : content.places()) {
      places.add(NotebookJson.writePlace(place));
    }
    root.add(PLACES_KEY, places);
    if (content.kind() == LiveKind.PHOTOS) {
      JsonArray photos = new JsonArray();
      for (LivePhoto photo : content.photos()) {
        photos.add(writePhoto(photo));
      }
      root.add(PHOTOS_KEY, photos);
    }
    return root;
  }

  static JsonObject writePhoto(LivePhoto photo) {
    JsonObject json = new JsonObject();
    json.addProperty(ID_KEY, photo.id());
    json.addProperty(AUTHOR_ID_KEY, photo.authorId().toString());
    json.addProperty(AUTHOR_KEY, photo.author());
    json.addProperty(TAKEN_KEY, photo.taken());
    return json;
  }

  /** A photo, or null without its id or who added it: there would be no picture to show. */
  static @Nullable LivePhoto readPhoto(JsonObject json) {
    String id = LiveIds.clean(NotebookJson.string(json, ID_KEY));
    UUID author = uuid(json, AUTHOR_ID_KEY);
    return id.isEmpty() || author == null
        ? null
        : new LivePhoto(
            id,
            author,
            NotebookJson.string(json, AUTHOR_KEY),
            number(json, TAKEN_KEY, LivePhoto.MAX_TAKEN));
  }

  /** A card of the notebook file, and who it is given to. */
  static JsonObject writeCard(Card card) {
    JsonObject json = NotebookJson.writeCard(card);
    if (!card.people().isEmpty()) {
      JsonArray people = new JsonArray();
      for (UUID person : card.people()) {
        people.add(person.toString());
      }
      json.add(PEOPLE_KEY, people);
    }
    // One entry per subtask, in the same order.
    JsonArray subtasks = NotebookJson.array(json, NotebookJson.SUBTASKS_KEY);
    for (int index = 0; index < subtasks.size(); index++) {
      UUID person = card.subtasks().get(index).person();
      if (person != null) {
        subtasks.get(index).getAsJsonObject().addProperty(PERSON_KEY, person.toString());
      }
    }
    return json;
  }

  static Card readCard(JsonObject json) {
    List<UUID> people = new ArrayList<>();
    for (JsonElement element : NotebookJson.array(json, PEOPLE_KEY)) {
      UUID person =
          element instanceof JsonPrimitive text && text.isString()
              ? uuid(text.getAsString())
              : null;
      if (person != null) {
        people.add(person);
      }
    }
    return NotebookJson.readCard(json, people, subtask -> uuid(subtask, PERSON_KEY));
  }

  /** A live board's content, or empty when the bytes are too many or not its JSON. */
  public static Optional<LiveContent> read(byte[] bytes) {
    if (bytes.length > NotebookLimits.MAX_LIVE_BOARD_BYTES) {
      return Optional.empty();
    }
    try {
      return Optional.of(fromJson(NotebookJson.parseObject(NotebookJson.utf8(bytes))));
    } catch (NotebookFormatException unreadable) {
      return Optional.empty();
    }
  }

  /**
   * @throws NotebookFormatException for a kind only a later version knows
   */
  static LiveContent fromJson(JsonObject root) throws NotebookFormatException {
    LiveKind kind = LiveKind.fromId(NotebookJson.string(root, KIND_KEY));
    if (kind == null) {
      throw new NotebookFormatException("unknown kind");
    }
    Set<String> ids = new HashSet<>();
    List<LiveColumn> columns = new ArrayList<>();
    int cardsLeft = NotebookLimits.MAX_CARDS_PER_BOARD;
    for (JsonElement element : NotebookJson.array(root, COLUMNS_KEY)) {
      if (columns.size() >= NotebookLimits.MAX_COLUMNS_PER_BOARD) {
        break;
      }
      if (!(element instanceof JsonObject column)) {
        continue;
      }
      List<LiveCard> cards = new ArrayList<>();
      for (JsonElement cardElement : NotebookJson.array(column, CARDS_KEY)) {
        if (cardsLeft == 0) {
          break;
        }
        if (cardElement instanceof JsonObject card) {
          cards.add(new LiveCard(uniqueId(card, ids), readCard(card)));
          cardsLeft--;
        }
      }
      columns.add(
          new LiveColumn(uniqueId(column, ids), NotebookJson.string(column, TITLE_KEY), cards));
    }
    List<Place> places = new ArrayList<>();
    for (JsonElement element : NotebookJson.array(root, PLACES_KEY)) {
      if (places.size() >= NotebookLimits.MAX_PLACES) {
        break;
      }
      if (element instanceof JsonObject place) {
        places.add(NotebookJson.readPlace(place));
      }
    }
    List<LivePhoto> photos = new ArrayList<>();
    for (JsonElement element : NotebookJson.array(root, PHOTOS_KEY)) {
      LivePhoto photo = element instanceof JsonObject object ? readPhoto(object) : null;
      if (photo != null) {
        photos.add(photo);
      }
    }
    String title = NotebookJson.string(root, TITLE_KEY);
    String icon = NotebookJson.readIcon(root);
    return switch (kind) {
      case BOARD -> LiveContent.normalized(title, icon, columns, places);
      case PLACES -> LiveContent.ofPlaces(title, icon, places);
      case PHOTOS -> LiveContent.ofPhotos(title, icon, photos);
    };
  }

  private static String uniqueId(JsonObject json, Set<String> ids) {
    String id = LiveIds.clean(NotebookJson.string(json, ID_KEY));
    while (id.isEmpty() || !ids.add(id)) {
      id = LiveIds.newId();
    }
    return id;
  }

  /**
   * A private board sent to become a live one, in the format of a shared board ({@link
   * SharedContent}): its columns and cards get their ids here.
   *
   * @return empty when the bytes are too many, unreadable or hold no board
   */
  public static Optional<LiveContent> readPrivate(byte[] bytes) {
    if (bytes.length > NotebookLimits.MAX_LIVE_BOARD_BYTES) {
      return Optional.empty();
    }
    try {
      Notebook read = NotebookJson.parse(NotebookJson.utf8(bytes)).notebook();
      return read.boards().isEmpty()
          ? Optional.empty()
          : Optional.of(LiveContent.of(read.boards().getFirst(), read.places()));
    } catch (NotebookFormatException unreadable) {
      return Optional.empty();
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Field helpers shared with LiveMessages and StoredBoard.

  static int integer(JsonObject json, String key) {
    return (int) number(json, key, Integer.MAX_VALUE);
  }

  /** A whole number from 0 to {@code max}; 0 when missing or anything else. */
  static long number(JsonObject json, String key, long max) {
    if (json.get(key) instanceof JsonPrimitive primitive && primitive.isNumber()) {
      double value = primitive.getAsDouble();
      return value >= 0 && value <= max && value == Math.rint(value) ? (long) value : 0;
    }
    return 0;
  }

  /** The UUID under {@code key}, or null when it is not one. */
  static @Nullable UUID uuid(JsonObject json, String key) {
    return uuid(NotebookJson.string(json, key));
  }

  private static @Nullable UUID uuid(String text) {
    try {
      return UUID.fromString(text);
    } catch (IllegalArgumentException notOne) {
      return null;
    }
  }
}
