package com.einsteinmods.notebook.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * {@link LiveRequest}s and {@link LiveUpdate}s as compact JSON objects, their kind under {@code
 * "t"}. Read whitelist-first, like a notebook file: an unknown kind, or one without the field it
 * needs, is empty and dropped by whoever reads it, so a message from another build never throws or
 * drops the connection. A board's whole content does not go in here but next to it ({@link
 * LiveJson}), already encoded.
 */
public final class LiveMessages {
  /** Largest revision a JSON number carries exactly. */
  private static final long MAX_REVISION = 1L << 53;

  private static final String KIND = "t";
  private static final String BOARD = "board";
  private static final String BOARDS = "boards";
  private static final String CARD = "card";
  private static final String COLUMN = "column";
  private static final String BEFORE = "before";
  private static final String CONTENT = "content";
  private static final String PLACE = "place";
  private static final String TITLE = "title";
  private static final String TEXT = "text";
  private static final String DONE = "done";
  private static final String INDEX = "index";
  private static final String CHANGE = "change";
  private static final String NUMBER = "n";
  private static final String REVISION = "rev";
  private static final String GUESTS = "guests";
  private static final String PLAYER = "player";
  private static final String NAME = "name";
  private static final String ROLE = "role";
  private static final String OWNER = "owner";
  private static final String OWNER_ID = "ownerId";
  private static final String REASON = "reason";
  private static final String WHO = "who";
  private static final String EDITORS = "editors";
  private static final String MEMBERS = "members";
  private static final String INVITED = "invited";
  private static final String FACES = "faces";
  private static final String LOOKING = "looking";
  private static final String POINT = "point";

  /** Short: these travel several times per second. */
  private static final String X = "x";

  private static final String Y = "y";
  private static final String HEADER = "h";

  private static final String HELLO = "hello";
  private static final String VIEW = "view";
  private static final String FOLLOW = "follow";
  private static final String FOLLOWING = "following";
  private static final String ITEMS = "items";
  private static final String ITEM = "item";
  private static final String UNVIEW = "unview";
  private static final String EDIT = "edit";
  private static final String END_EDIT = "end_edit";
  private static final String CREATE = "create";
  private static final String ASK_MEMBERS = "ask_members";
  private static final String SET_GUEST = "set_guest";
  private static final String REMOVE = "remove";
  private static final String ACCEPT = "accept";
  private static final String LEAVE = "leave";
  private static final String STOP = "stop";
  private static final String STOP_DONE = "stop_done";
  private static final String STOP_FAILED = "stop_failed";

  private static final String LISTED = "listed";
  private static final String UNLISTED = "unlisted";
  private static final String SNAPSHOT = "snapshot";
  private static final String CHANGED = "changed";
  private static final String APPLIED = "applied";
  private static final String REFUSED = "refused";
  private static final String EDIT_GRANTED = "edit_granted";
  private static final String EDITOR = "editor";
  private static final String CREATED = "created";
  private static final String FINAL = "final";
  private static final String ASSIGNED = "assigned";

  private static final String RENAME_BOARD = "rename_board";
  private static final String ADD_COLUMN = "add_column";
  private static final String RENAME_COLUMN = "rename_column";
  private static final String MOVE_COLUMN = "move_column";
  private static final String DELETE_COLUMN = "delete_column";
  private static final String ADD_CARD = "add_card";
  private static final String REPLACE_CARD = "replace_card";
  private static final String MOVE_CARD = "move_card";
  private static final String DELETE_CARD = "delete_card";
  private static final String ADD_PLACES = "add_places";
  private static final String REPLACE_PLACE = "replace_place";
  private static final String DELETE_PLACE = "delete_place";
  private static final String PLACES = "places";
  private static final String PHOTO = "photo";
  private static final String ADD_PHOTO = "add_photo";
  private static final String DELETE_PHOTO = "delete_photo";
  private static final String GET_PHOTO = "get_photo";
  private static final String PHOTO_ADDED = "photo_added";
  private static final String PHOTO_DATA = "photo_data";
  private static final String TAKEN = "taken";
  private static final String OF = "of";
  private static final String TICK_CARD = "tick_card";
  private static final String TICK_SUBTASK = "tick_subtask";

  private LiveMessages() {}

  // ---------------------------------------------------------------------------------------------
  // Changes.

  static JsonObject writeChange(BoardChange change) {
    return switch (change) {
      case BoardChange.RenameBoard(String title, String icon) -> {
        JsonObject json = with(kind(RENAME_BOARD), TITLE, title);
        NotebookJson.writeIcon(json, icon);
        yield json;
      }
      case BoardChange.AddColumn(String column, String title) ->
          with(with(kind(ADD_COLUMN), COLUMN, column), TITLE, title);
      case BoardChange.RenameColumn(String column, String title) ->
          with(with(kind(RENAME_COLUMN), COLUMN, column), TITLE, title);
      case BoardChange.MoveColumn(String column, String before) ->
          with(with(kind(MOVE_COLUMN), COLUMN, column), BEFORE, before);
      case BoardChange.DeleteColumn(String column) -> with(kind(DELETE_COLUMN), COLUMN, column);
      case BoardChange.AddCard(String column, String card, Card content, Place place) ->
          withCard(with(with(kind(ADD_CARD), COLUMN, column), CARD, card), content, place);
      case BoardChange.ReplaceCard(String card, Card content, Place place) ->
          withCard(with(kind(REPLACE_CARD), CARD, card), content, place);
      case BoardChange.TickCard(String card, boolean done) ->
          withDone(with(kind(TICK_CARD), CARD, card), done);
      case BoardChange.TickSubtask(String card, int index, String text, boolean done) -> {
        JsonObject json = with(with(kind(TICK_SUBTASK), CARD, card), TEXT, text);
        json.addProperty(INDEX, index);
        yield withDone(json, done);
      }
      case BoardChange.MoveCard(String card, String column, String before) ->
          with(with(with(kind(MOVE_CARD), CARD, card), COLUMN, column), BEFORE, before);
      case BoardChange.DeleteCard(String card) -> with(kind(DELETE_CARD), CARD, card);
      case BoardChange.AddPlaces(List<Place> places) -> {
        JsonObject json = kind(ADD_PLACES);
        JsonArray list = new JsonArray();
        for (Place place : places) {
          list.add(NotebookJson.writePlace(place));
        }
        json.add(PLACES, list);
        yield json;
      }
      case BoardChange.ReplacePlace(Place place) -> {
        JsonObject json = kind(REPLACE_PLACE);
        json.add(PLACE, NotebookJson.writePlace(place));
        yield json;
      }
      case BoardChange.DeletePlace(String place) -> with(kind(DELETE_PLACE), PLACE, place);
      case BoardChange.AddPhoto(LivePhoto photo) -> {
        JsonObject json = kind(ADD_PHOTO);
        json.add(PHOTO, LiveJson.writePhoto(photo));
        yield json;
      }
      case BoardChange.DeletePhoto(String photo) -> with(kind(DELETE_PHOTO), PHOTO, photo);
    };
  }

  private static JsonObject withDone(JsonObject json, boolean done) {
    json.addProperty(DONE, done);
    return json;
  }

  private static JsonObject withCard(JsonObject json, Card content, @Nullable Place place) {
    json.add(CONTENT, LiveJson.writeCard(content));
    if (place != null) {
      json.add(PLACE, NotebookJson.writePlace(place));
    }
    return json;
  }

  /** A change, or null when its kind is unknown or it lacks an id or the card it needs. */
  static @Nullable BoardChange readChange(JsonObject json) {
    String title = NotebookLimits.title(NotebookJson.string(json, TITLE));
    String column = id(json, COLUMN);
    String card = id(json, CARD);
    String before = id(json, BEFORE);
    Card content =
        json.get(CONTENT) instanceof JsonObject object ? LiveJson.readCard(object) : null;
    Place place =
        json.get(PLACE) instanceof JsonObject object ? NotebookJson.readPlace(object) : null;
    return switch (NotebookJson.string(json, KIND)) {
      case RENAME_BOARD ->
          new BoardChange.RenameBoard(title, NotebookLimits.itemId(NotebookJson.readIcon(json)));
      case ADD_COLUMN -> column.isEmpty() ? null : new BoardChange.AddColumn(column, title);
      case RENAME_COLUMN -> column.isEmpty() ? null : new BoardChange.RenameColumn(column, title);
      case MOVE_COLUMN -> column.isEmpty() ? null : new BoardChange.MoveColumn(column, before);
      case DELETE_COLUMN -> column.isEmpty() ? null : new BoardChange.DeleteColumn(column);
      case ADD_CARD ->
          column.isEmpty() || card.isEmpty() || content == null
              ? null
              : new BoardChange.AddCard(column, card, content, place);
      case REPLACE_CARD ->
          card.isEmpty() || content == null
              ? null
              : new BoardChange.ReplaceCard(card, content, place);
      case MOVE_CARD ->
          card.isEmpty() || column.isEmpty()
              ? null
              : new BoardChange.MoveCard(card, column, before);
      case TICK_CARD ->
          card.isEmpty() ? null : new BoardChange.TickCard(card, NotebookJson.bool(json, DONE));
      case TICK_SUBTASK ->
          card.isEmpty()
              ? null
              : new BoardChange.TickSubtask(
                  card,
                  LiveJson.integer(json, INDEX),
                  NotebookLimits.subtask(NotebookJson.string(json, TEXT)),
                  NotebookJson.bool(json, DONE));
      case DELETE_CARD -> card.isEmpty() ? null : new BoardChange.DeleteCard(card);
      case ADD_PLACES -> {
        List<Place> places = new ArrayList<>();
        for (JsonElement element : NotebookJson.array(json, PLACES)) {
          if (element instanceof JsonObject object && places.size() < NotebookLimits.MAX_PLACES) {
            places.add(NotebookJson.readPlace(object));
          }
        }
        yield places.isEmpty() ? null : new BoardChange.AddPlaces(places);
      }
      case REPLACE_PLACE -> place == null ? null : new BoardChange.ReplacePlace(place);
      case DELETE_PLACE -> {
        String gone = NotebookLimits.placeId(NotebookJson.string(json, PLACE));
        yield gone.isEmpty() ? null : new BoardChange.DeletePlace(gone);
      }
      case ADD_PHOTO -> {
        LivePhoto photo =
            json.get(PHOTO) instanceof JsonObject object ? LiveJson.readPhoto(object) : null;
        yield photo == null ? null : new BoardChange.AddPhoto(photo);
      }
      case DELETE_PHOTO -> {
        String gone = id(json, PHOTO);
        yield gone.isEmpty() ? null : new BoardChange.DeletePhoto(gone);
      }
      default -> null;
    };
  }

  // ---------------------------------------------------------------------------------------------
  // Requests (client to server).

  public static byte[] write(LiveRequest request) {
    JsonObject json =
        switch (request) {
          case LiveRequest.Hello() -> kind(HELLO);
          case LiveRequest.View(String board) -> about(VIEW, board);
          case LiveRequest.Unview() -> kind(UNVIEW);
          case LiveRequest.Follow(List<ItemRef> items) -> {
            JsonObject object = kind(FOLLOW);
            JsonArray list = new JsonArray();
            for (ItemRef each : items) {
              list.add(withRef(new JsonObject(), each));
            }
            object.add(ITEMS, list);
            yield object;
          }
          case LiveRequest.Point(Pointer pointer) -> withPointer(kind(POINT), pointer);
          case LiveRequest.Edit(String board, String card) -> with(about(EDIT, board), CARD, card);
          case LiveRequest.EndEdit(String board, String card) ->
              with(about(END_EDIT, board), CARD, card);
          case LiveRequest.Change(String board, int number, BoardChange change) -> {
            JsonObject object = about(CHANGE, board);
            object.addProperty(NUMBER, number);
            object.add(CHANGE, writeChange(change));
            yield object;
          }
          case LiveRequest.Create(int number, List<LiveRequest.Guest> guests, LiveKind of) -> {
            JsonObject object = with(kind(CREATE), OF, of.id());
            object.addProperty(NUMBER, number);
            JsonArray list = new JsonArray();
            for (LiveRequest.Guest guest : guests) {
              list.add(withGuest(new JsonObject(), guest));
            }
            object.add(GUESTS, list);
            yield object;
          }
          case LiveRequest.AddPhoto(String board, int number, long taken) -> {
            JsonObject object = about(ADD_PHOTO, board);
            object.addProperty(NUMBER, number);
            object.addProperty(TAKEN, taken);
            yield object;
          }
          case LiveRequest.GetPhoto(String board, String photo) ->
              with(about(GET_PHOTO, board), PHOTO, photo);
          case LiveRequest.AskMembers(String board) -> about(ASK_MEMBERS, board);
          case LiveRequest.SetGuest(String board, LiveRequest.Guest guest) ->
              withGuest(about(SET_GUEST, board), guest);
          case LiveRequest.Remove(String board, UUID player) ->
              with(about(REMOVE, board), PLAYER, player.toString());
          case LiveRequest.Accept(String board) -> about(ACCEPT, board);
          case LiveRequest.Leave(String board) -> about(LEAVE, board);
          case LiveRequest.Stop(String board) -> about(STOP, board);
          case LiveRequest.StopDone(String board) -> about(STOP_DONE, board);
          case LiveRequest.StopFailed(String board) -> about(STOP_FAILED, board);
        };
    return LiveJson.bytes(json);
  }

  public static Optional<LiveRequest> readRequest(byte[] bytes) {
    JsonObject json = parse(bytes);
    if (json == null) {
      return Optional.empty();
    }
    String board = id(json, BOARD);
    LiveRequest.Guest guest = guest(json);
    LiveRequest read =
        switch (NotebookJson.string(json, KIND)) {
          case HELLO -> new LiveRequest.Hello();
          case UNVIEW -> new LiveRequest.Unview();
          case FOLLOW -> {
            List<ItemRef> items = new ArrayList<>();
            for (JsonElement element : NotebookJson.array(json, ITEMS)) {
              if (element instanceof JsonObject object && items.size() < Pin.MAX) {
                items.add(ref(object));
              }
            }
            yield new LiveRequest.Follow(items);
          }
          case CREATE -> {
            List<LiveRequest.Guest> guests = new ArrayList<>();
            for (JsonElement element : NotebookJson.array(json, GUESTS)) {
              LiveRequest.Guest each = element instanceof JsonObject object ? guest(object) : null;
              if (each != null && guests.size() < NotebookLimits.MAX_LIVE_MEMBERS) {
                guests.add(each);
              }
            }
            LiveKind of = LiveKind.fromId(NotebookJson.string(json, OF));
            yield of == null
                ? null
                : new LiveRequest.Create(LiveJson.integer(json, NUMBER), guests, of);
          }
          case VIEW -> new LiveRequest.View(board);
          case POINT -> new LiveRequest.Point(pointer(json));
          case EDIT -> new LiveRequest.Edit(board, id(json, CARD));
          case END_EDIT -> new LiveRequest.EndEdit(board, id(json, CARD));
          case CHANGE -> {
            BoardChange change =
                json.get(CHANGE) instanceof JsonObject object ? readChange(object) : null;
            yield change == null
                ? null
                : new LiveRequest.Change(board, LiveJson.integer(json, NUMBER), change);
          }
          case ADD_PHOTO ->
              new LiveRequest.AddPhoto(
                  board,
                  LiveJson.integer(json, NUMBER),
                  LiveJson.number(json, TAKEN, LivePhoto.MAX_TAKEN));
          case GET_PHOTO -> new LiveRequest.GetPhoto(board, id(json, PHOTO));
          case ASK_MEMBERS -> new LiveRequest.AskMembers(board);
          case SET_GUEST -> guest == null ? null : new LiveRequest.SetGuest(board, guest);
          case REMOVE -> guest == null ? null : new LiveRequest.Remove(board, guest.player());
          case ACCEPT -> new LiveRequest.Accept(board);
          case LEAVE -> new LiveRequest.Leave(board);
          case STOP -> new LiveRequest.Stop(board);
          case STOP_DONE -> new LiveRequest.StopDone(board);
          case STOP_FAILED -> new LiveRequest.StopFailed(board);
          default -> null;
        };
    return Optional.ofNullable(read);
  }

  // ---------------------------------------------------------------------------------------------
  // Updates (server to client).

  public static byte[] write(LiveUpdate update) {
    return LiveJson.bytes(toJson(update));
  }

  static JsonObject toJson(LiveUpdate update) {
    return switch (update) {
      case LiveUpdate.Boards(List<LiveUpdate.Entry> entries) -> {
        JsonObject json = kind(BOARDS);
        JsonArray list = new JsonArray();
        for (LiveUpdate.Entry entry : entries) {
          list.add(withEntry(new JsonObject(), entry));
        }
        json.add(BOARDS, list);
        yield json;
      }
      case LiveUpdate.Listed(LiveUpdate.Entry entry) -> withEntry(kind(LISTED), entry);
      case LiveUpdate.Unlisted(
              String board,
              LiveUpdate.Reason reason,
              String title,
              String owner,
              LiveKind of) -> {
        JsonObject json = with(with(about(UNLISTED, board), TITLE, title), OWNER, owner);
        json.addProperty(OF, of.id());
        json.addProperty(REASON, reason.ordinal());
        yield json;
      }
      case LiveUpdate.Snapshot(String board, long revision, Map<String, String> editors) -> {
        JsonObject json = about(SNAPSHOT, board);
        json.addProperty(REVISION, revision);
        JsonObject names = new JsonObject();
        editors.forEach(names::addProperty);
        json.add(EDITORS, names);
        yield json;
      }
      case LiveUpdate.Changed(String board, long revision, BoardChange change) -> {
        JsonObject json = about(CHANGED, board);
        json.addProperty(REVISION, revision);
        json.add(CHANGE, writeChange(change));
        yield json;
      }
      case LiveUpdate.Applied(String board, long revision, int number) -> {
        JsonObject json = about(APPLIED, board);
        json.addProperty(REVISION, revision);
        json.addProperty(NUMBER, number);
        yield json;
      }
      case LiveUpdate.Refused(String board, int number, LiveRefusal why, String who) -> {
        JsonObject json = with(with(about(REFUSED, board), REASON, why.id()), WHO, who);
        json.addProperty(NUMBER, number);
        yield json;
      }
      case LiveUpdate.EditGranted(String board, String card) ->
          with(about(EDIT_GRANTED, board), CARD, card);
      case LiveUpdate.Editor(String board, String card, String who) ->
          with(with(about(EDITOR, board), CARD, card), WHO, who);
      case LiveUpdate.Created(int number, String board) -> {
        JsonObject json = about(CREATED, board);
        json.addProperty(NUMBER, number);
        yield json;
      }
      case LiveUpdate.Invited(
              String board,
              String title,
              UUID ownerId,
              String owner,
              LiveRole role,
              LiveKind of) ->
          withEntry(
              kind(INVITED), new LiveUpdate.Entry(board, title, "", ownerId, owner, role, of));
      case LiveUpdate.Members(String board, List<LiveUpdate.Member> members) -> {
        JsonObject json = about(MEMBERS, board);
        JsonArray list = new JsonArray();
        for (LiveUpdate.Member member : members) {
          list.add(writeMember(member));
        }
        json.add(MEMBERS, list);
        yield json;
      }
      case LiveUpdate.Faces(String board, List<LiveUpdate.Face> faces) -> {
        JsonObject json = about(FACES, board);
        JsonArray list = new JsonArray();
        for (LiveUpdate.Face face : faces) {
          list.add(writeFace(face));
        }
        json.add(FACES, list);
        yield json;
      }
      case LiveUpdate.Looking(String board, UUID player, boolean looking) -> {
        JsonObject json = with(about(LOOKING, board), PLAYER, player.toString());
        if (looking) {
          json.addProperty(LOOKING, true);
        }
        yield json;
      }
      case LiveUpdate.Pointed(String board, UUID player, Pointer pointer) ->
          withPointer(with(about(POINT, board), PLAYER, player.toString()), pointer);
      case LiveUpdate.Assigned(String board, String title, String card, UUID whoId, String who) ->
          with(
              with(
                  with(with(about(ASSIGNED, board), TITLE, title), TEXT, card),
                  PLAYER,
                  whoId.toString()),
              WHO,
              who);
      case LiveUpdate.PhotoAdded(
              String board,
              int number,
              String title,
              UUID whoId,
              String who) -> {
        JsonObject json = with(with(about(PHOTO_ADDED, board), TITLE, title), WHO, who);
        json.addProperty(NUMBER, number);
        yield with(json, PLAYER, whoId.toString());
      }
      case LiveUpdate.PhotoData(String board, String photo) ->
          with(about(PHOTO_DATA, board), PHOTO, photo);
      case LiveUpdate.Following() -> kind(FOLLOWING);
      case LiveUpdate.Item(ItemRef ref, Followed now) -> {
        JsonObject object = withRef(kind(ITEM), ref);
        Card card = now.card();
        if (card != null) {
          object.add(CONTENT, LiveJson.writeCard(card));
        }
        Place place = now.place();
        if (place != null) {
          object.add(PLACE, NotebookJson.writePlace(place));
        }
        yield object;
      }
      case LiveUpdate.Final(String board) -> about(FINAL, board);
    };
  }

  public static Optional<LiveUpdate> readUpdate(byte[] bytes) {
    JsonObject json = parse(bytes);
    return json == null ? Optional.empty() : Optional.ofNullable(updateFrom(json));
  }

  static @Nullable LiveUpdate updateFrom(JsonObject json) {
    String board = id(json, BOARD);
    LiveUpdate.Entry entry = entry(json);
    return switch (NotebookJson.string(json, KIND)) {
      case BOARDS -> {
        List<LiveUpdate.Entry> entries = new ArrayList<>();
        for (JsonElement element : NotebookJson.array(json, BOARDS)) {
          LiveUpdate.Entry each = element instanceof JsonObject object ? entry(object) : null;
          if (each != null) {
            entries.add(each);
          }
        }
        yield new LiveUpdate.Boards(entries);
      }
      case LISTED -> entry == null ? null : new LiveUpdate.Listed(entry);
      case UNLISTED -> {
        LiveKind of = LiveKind.fromId(NotebookJson.string(json, OF));
        yield new LiveUpdate.Unlisted(
            board,
            LiveUpdate.Reason.fromIndex(LiveJson.integer(json, REASON)),
            line(json, TITLE),
            line(json, OWNER),
            of == null ? LiveKind.BOARD : of);
      }
      case SNAPSHOT -> {
        Map<String, String> editors = new HashMap<>();
        if (json.get(EDITORS) instanceof JsonObject names) {
          for (Map.Entry<String, JsonElement> each : names.entrySet()) {
            if (each.getValue() instanceof JsonPrimitive name && name.isString()) {
              editors.put(LiveIds.clean(each.getKey()), NotebookLimits.title(name.getAsString()));
            }
          }
        }
        yield new LiveUpdate.Snapshot(board, revision(json), editors);
      }
      case CHANGED -> {
        BoardChange change =
            json.get(CHANGE) instanceof JsonObject object ? readChange(object) : null;
        yield change == null ? null : new LiveUpdate.Changed(board, revision(json), change);
      }
      case APPLIED -> new LiveUpdate.Applied(board, revision(json), LiveJson.integer(json, NUMBER));
      case REFUSED -> {
        LiveRefusal why = LiveRefusal.fromId(NotebookJson.string(json, REASON));
        yield new LiveUpdate.Refused(
            board,
            LiveJson.integer(json, NUMBER),
            why == null ? LiveRefusal.INVALID : why,
            line(json, WHO));
      }
      case EDIT_GRANTED -> new LiveUpdate.EditGranted(board, id(json, CARD));
      case EDITOR -> new LiveUpdate.Editor(board, id(json, CARD), line(json, WHO));
      case CREATED -> new LiveUpdate.Created(LiveJson.integer(json, NUMBER), board);
      case INVITED ->
          entry == null
              ? null
              : new LiveUpdate.Invited(
                  entry.board(),
                  entry.title(),
                  entry.ownerId(),
                  entry.owner(),
                  entry.role(),
                  entry.kind());
      case MEMBERS -> {
        List<LiveUpdate.Member> members = new ArrayList<>();
        for (JsonElement element : NotebookJson.array(json, MEMBERS)) {
          LiveUpdate.Member member = element instanceof JsonObject object ? member(object) : null;
          if (member != null) {
            members.add(member);
          }
        }
        yield new LiveUpdate.Members(board, members);
      }
      case FACES -> {
        List<LiveUpdate.Face> faces = new ArrayList<>();
        for (JsonElement element : NotebookJson.array(json, FACES)) {
          LiveUpdate.Face face = element instanceof JsonObject object ? face(object) : null;
          if (face != null) {
            faces.add(face);
          }
        }
        yield new LiveUpdate.Faces(board, faces);
      }
      case LOOKING -> {
        UUID player = LiveJson.uuid(json, PLAYER);
        yield player == null
            ? null
            : new LiveUpdate.Looking(board, player, NotebookJson.bool(json, LOOKING));
      }
      case POINT -> {
        UUID player = LiveJson.uuid(json, PLAYER);
        yield player == null ? null : new LiveUpdate.Pointed(board, player, pointer(json));
      }
      case ASSIGNED -> {
        UUID player = LiveJson.uuid(json, PLAYER);
        yield player == null
            ? null
            : new LiveUpdate.Assigned(
                board, line(json, TITLE), line(json, TEXT), player, line(json, WHO));
      }
      case PHOTO_ADDED -> {
        UUID player = LiveJson.uuid(json, PLAYER);
        yield player == null
            ? null
            : new LiveUpdate.PhotoAdded(
                board, LiveJson.integer(json, NUMBER), line(json, TITLE), player, line(json, WHO));
      }
      case PHOTO_DATA -> new LiveUpdate.PhotoData(board, id(json, PHOTO));
      case FOLLOWING -> new LiveUpdate.Following();
      case ITEM ->
          new LiveUpdate.Item(
              ref(json),
              new Followed(
                  json.get(CONTENT) instanceof JsonObject card ? LiveJson.readCard(card) : null,
                  json.get(PLACE) instanceof JsonObject place
                      ? NotebookJson.readPlace(place)
                      : null));
      case FINAL -> new LiveUpdate.Final(board);
      default -> null;
    };
  }

  // ---------------------------------------------------------------------------------------------
  // Parts.

  private static @Nullable JsonObject parse(byte[] bytes) {
    if (bytes.length > NotebookLimits.MAX_LIVE_MESSAGE_BYTES) {
      return null;
    }
    try {
      return NotebookJson.parseObject(NotebookJson.utf8(bytes));
    } catch (NotebookFormatException unreadable) {
      return null;
    }
  }

  private static JsonObject kind(String kind) {
    return with(new JsonObject(), KIND, kind);
  }

  private static JsonObject withRef(JsonObject json, ItemRef ref) {
    return with(with(json, BOARD, ref.board()), ITEM, ref.item());
  }

  private static ItemRef ref(JsonObject json) {
    return new ItemRef(NotebookJson.string(json, BOARD), NotebookJson.string(json, ITEM));
  }

  private static JsonObject about(String kind, String board) {
    return with(kind(kind), BOARD, board);
  }

  private static JsonObject with(JsonObject json, String key, String value) {
    json.addProperty(key, value);
    return json;
  }

  private static JsonObject withGuest(JsonObject json, LiveRequest.Guest guest) {
    return with(with(json, PLAYER, guest.player().toString()), ROLE, guest.role().id());
  }

  private static LiveRequest.@Nullable Guest guest(JsonObject json) {
    UUID player = LiveJson.uuid(json, PLAYER);
    return player == null
        ? null
        : new LiveRequest.Guest(player, LiveRole.guest(NotebookJson.string(json, ROLE)));
  }

  private static JsonObject withEntry(JsonObject json, LiveUpdate.Entry entry) {
    with(with(json, BOARD, entry.board()), TITLE, entry.title());
    NotebookJson.writeIcon(json, entry.icon());
    with(with(json, OWNER_ID, entry.ownerId().toString()), OWNER, entry.owner());
    return with(with(json, ROLE, entry.role().id()), OF, entry.kind().id());
  }

  private static LiveUpdate.@Nullable Entry entry(JsonObject json) {
    String board = id(json, BOARD);
    UUID owner = LiveJson.uuid(json, OWNER_ID);
    LiveRole role = LiveRole.fromId(NotebookJson.string(json, ROLE));
    LiveKind of = LiveKind.fromId(NotebookJson.string(json, OF));
    return board.isEmpty() || owner == null || of == null
        ? null
        : new LiveUpdate.Entry(
            board,
            line(json, TITLE),
            NotebookLimits.itemId(NotebookJson.readIcon(json)),
            owner,
            line(json, OWNER),
            role == null ? LiveRole.VIEW : role,
            of);
  }

  static JsonObject writeMember(LiveUpdate.Member member) {
    JsonObject json = new JsonObject();
    with(with(json, PLAYER, member.player().toString()), NAME, member.name());
    with(json, ROLE, member.role().id());
    if (member.invited()) {
      json.addProperty(INVITED, true);
    }
    return json;
  }

  static LiveUpdate.@Nullable Member member(JsonObject json) {
    UUID player = LiveJson.uuid(json, PLAYER);
    return player == null
        ? null
        : new LiveUpdate.Member(
            player,
            line(json, NAME),
            LiveRole.guest(NotebookJson.string(json, ROLE)),
            NotebookJson.bool(json, INVITED));
  }

  /** Leaves out what is empty or zero. */
  private static JsonObject withPointer(JsonObject json, Pointer pointer) {
    if (pointer.away()) {
      return json;
    }
    with(json, COLUMN, pointer.column());
    if (!pointer.card().isEmpty()) {
      with(json, CARD, pointer.card());
    }
    if (pointer.header()) {
      json.addProperty(HEADER, true);
    }
    json.addProperty(X, pointer.x());
    json.addProperty(Y, pointer.y());
    return json;
  }

  private static Pointer pointer(JsonObject json) {
    String column = id(json, COLUMN);
    return column.isEmpty()
        ? Pointer.AWAY
        : new Pointer(
            column,
            id(json, CARD),
            NotebookJson.bool(json, HEADER),
            LiveJson.integer(json, X),
            LiveJson.integer(json, Y));
  }

  private static JsonObject writeFace(LiveUpdate.Face face) {
    JsonObject json = new JsonObject();
    with(with(json, PLAYER, face.player().toString()), NAME, face.name());
    if (face.looking()) {
      json.addProperty(LOOKING, true);
    }
    return json;
  }

  private static LiveUpdate.@Nullable Face face(JsonObject json) {
    UUID player = LiveJson.uuid(json, PLAYER);
    return player == null
        ? null
        : new LiveUpdate.Face(player, line(json, NAME), NotebookJson.bool(json, LOOKING));
  }

  private static String id(JsonObject json, String key) {
    return LiveIds.clean(NotebookJson.string(json, key));
  }

  private static String line(JsonObject json, String key) {
    return NotebookLimits.title(NotebookJson.string(json, key));
  }

  private static long revision(JsonObject json) {
    return LiveJson.number(json, REVISION, MAX_REVISION);
  }
}
