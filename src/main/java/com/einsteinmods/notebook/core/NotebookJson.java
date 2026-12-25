package com.einsteinmods.notebook.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The notebook file format, version {@value #VERSION}:
 *
 * <pre>{@code
 * {"version": 1, "boards": [{"title": "…", "icon": "minecraft:chest", "columns": [{"title": "…",
 *   "cards": [{"title": "…", "text": "…", "done": false,
 *     "color": "red", "icon": "minecraft:diamond",
 *     "subtasks": [{"text": "…", "done": true}], "place": "<place id>"}]}]}],
 *  "note_boards": [{"title": "…", "icon": "minecraft:paper",
 *    "notes": [{"text": "…", "color": "yellow", "x": 10, "y": 20}]}],
 *  "places": [{"id": "<place id>", "name": "…", "x": 800, "y": 64, "z": -240,
 *    "dimension": "minecraft:overworld", "icon": "minecraft:compass", "color": "red"}],
 *  "pins": [{"board": "<live board id>", "item": "<card or place id>", "x": 0, "y": 5000}]
 * }</pre>
 *
 * <p>A card's {@code color}, {@code icon}, {@code subtasks} and {@code place}, and a place's {@code
 * icon} and {@code color}, are only written when set; {@code notes}, {@code places} and a card's
 * {@code place} were added after the first files: a file without them reads as no colour, no icon,
 * no subtasks, no notes, no places and no link, so files written before keep everything. They
 * stayed in version 1 because no build without them had been released yet. That is the only case
 * where a new field or section is safe without a version bump: an older reader ignores what it does
 * not know and drops it on its next save. After a release, a new field or section that the released
 * builds would drop needs a new version, so those builds open the file read-only instead.
 *
 * <p>The first files had one corkboard, its {@code notes} next to {@code boards}: they are read as
 * the first corkboard. A board's or corkboard's {@code icon} is only written when set.
 *
 * <p>A card's or note's {@code pin} ({@code {"x": 0, "y": 5000}}, a {@link Pin}) came after the
 * first release without a new version, on purpose: a 0.1.0 that saves the file only unpins it, and
 * nothing written is lost, while a new version would leave the whole notebook read-only there. The
 * same goes for {@code pins}, only written when there are any: {@link ItemPin}s, those of the
 * player's own places without a {@code board}.
 *
 * <p>Reading is whitelist-first: only these fields are read, anything else is ignored (later
 * versions add sections next to {@code boards}); a known field of the wrong type reads as its
 * default; texts are cleaned and lists clamped to {@link NotebookLimits}. Only a file that is not
 * strict JSON, is not an object, or carries no valid version is refused ({@link
 * NotebookFormatException}); a later version is read ({@link #parse}) but flagged, so it is never
 * saved over.
 */
public final class NotebookJson {
  public static final int VERSION = 1;

  private static final String VERSION_KEY = "version";
  private static final String BOARDS_KEY = "boards";
  private static final String COLUMNS_KEY = "columns";
  private static final String CARDS_KEY = "cards";
  private static final String TITLE_KEY = "title";
  private static final String TEXT_KEY = "text";
  private static final String DONE_KEY = "done";
  private static final String COLOR_KEY = "color";
  private static final String ICON_KEY = "icon";
  static final String SUBTASKS_KEY = "subtasks";
  private static final String NOTE_BOARDS_KEY = "note_boards";
  private static final String NOTES_KEY = "notes";
  private static final String X_KEY = "x";
  private static final String Y_KEY = "y";
  private static final String Z_KEY = "z";
  private static final String PLACES_KEY = "places";
  private static final String PLACE_KEY = "place";
  private static final String ID_KEY = "id";
  private static final String NAME_KEY = "name";
  private static final String DIMENSION_KEY = "dimension";
  private static final String PIN_KEY = "pin";
  private static final String PIN_CLEAR_KEY = "clear";
  private static final String PINS_KEY = "pins";
  private static final String PIN_BOARD_KEY = "board";
  private static final String PIN_ITEM_KEY = "item";
  private static final String EMPTY_TEXT = "";

  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();
  private static final TypeAdapter<JsonElement> ELEMENTS = GSON.getAdapter(JsonElement.class);

  private NotebookJson() {}

  public static String write(Notebook notebook) {
    return GSON.toJson(toJson(notebook));
  }

  /**
   * The same format on one line, without indentation: what a share carries ({@link SharedContent}).
   */
  public static String writeCompact(Notebook notebook) {
    return compact(toJson(notebook));
  }

  /** {@code json} on one line, as everything sent to another player is written. */
  static String compact(JsonObject json) {
    return COMPACT_GSON.toJson(json);
  }

  /** The text of {@code bytes}, which must be valid UTF-8 (nothing is replaced silently). */
  static String utf8(byte[] bytes) throws NotebookFormatException {
    try {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString();
    } catch (CharacterCodingException notText) {
      throw new NotebookFormatException("not UTF-8 text: " + notText.getMessage());
    }
  }

  private static JsonObject toJson(Notebook notebook) {
    JsonObject root = new JsonObject();
    root.addProperty(VERSION_KEY, VERSION);
    JsonArray boards = new JsonArray();
    for (Board board : notebook.boards()) {
      JsonObject boardJson = new JsonObject();
      boardJson.addProperty(TITLE_KEY, board.title());
      writeIcon(boardJson, board.icon());
      JsonArray columns = new JsonArray();
      for (Column column : board.columns()) {
        JsonObject columnJson = new JsonObject();
        columnJson.addProperty(TITLE_KEY, column.title());
        JsonArray cards = new JsonArray();
        for (Card card : column.cards()) {
          JsonObject cardJson = writeCard(card);
          writePin(cardJson, card.pin());
          cards.add(cardJson);
        }
        columnJson.add(CARDS_KEY, cards);
        columns.add(columnJson);
      }
      boardJson.add(COLUMNS_KEY, columns);
      boards.add(boardJson);
    }
    root.add(BOARDS_KEY, boards);
    JsonArray noteBoards = new JsonArray();
    for (NoteBoard board : notebook.noteBoards()) {
      JsonObject boardJson = new JsonObject();
      boardJson.addProperty(TITLE_KEY, board.title());
      writeIcon(boardJson, board.icon());
      JsonArray notes = new JsonArray();
      for (StickyNote note : board.notes()) {
        JsonObject noteJson = new JsonObject();
        noteJson.addProperty(TEXT_KEY, note.text());
        noteJson.addProperty(COLOR_KEY, note.color().id());
        noteJson.addProperty(X_KEY, note.x());
        noteJson.addProperty(Y_KEY, note.y());
        writePin(noteJson, note.pin());
        notes.add(noteJson);
      }
      boardJson.add(NOTES_KEY, notes);
      noteBoards.add(boardJson);
    }
    root.add(NOTE_BOARDS_KEY, noteBoards);
    JsonArray places = new JsonArray();
    for (Place place : notebook.places()) {
      places.add(writePlace(place));
    }
    root.add(PLACES_KEY, places);
    if (!notebook.itemPins().isEmpty()) {
      root.add(PINS_KEY, writeItemPins(notebook.itemPins()));
    }
    return root;
  }

  private static JsonArray writeItemPins(List<ItemPin> pins) {
    JsonArray list = new JsonArray();
    for (ItemPin each : pins) {
      JsonObject json = new JsonObject();
      if (each.ref().live()) {
        json.addProperty(PIN_BOARD_KEY, each.ref().board());
      }
      json.addProperty(PIN_ITEM_KEY, each.ref().item());
      writePinInto(json, each.pin());
      list.add(json);
    }
    return list;
  }

  /** The {@link Notebook} drops those that find nothing, repeat or are too many. */
  private static List<ItemPin> readItemPins(JsonObject root) {
    List<ItemPin> pins = new ArrayList<>();
    for (JsonElement element : array(root, PINS_KEY)) {
      if (element instanceof JsonObject json) {
        String board = string(json, PIN_BOARD_KEY);
        ItemRef ref = new ItemRef(board, string(json, PIN_ITEM_KEY));
        // A board's id that does not read must not turn its item into one of the player's own.
        if (ref.live() || board.isEmpty()) {
          pins.add(new ItemPin(ref, readPinFrom(json)));
        }
      }
    }
    return pins;
  }

  /** Only here, not in {@link #writeCard}: a live board's messages and file never carry it. */
  private static void writePin(JsonObject json, @Nullable Pin pin) {
    if (pin != null) {
      JsonObject pinJson = new JsonObject();
      writePinInto(pinJson, pin);
      json.add(PIN_KEY, pinJson);
    }
  }

  /** The pin of a card or note, or null; a coordinate missing or not a number reads as 0. */
  private static @Nullable Pin readPin(JsonObject json) {
    return json.get(PIN_KEY) instanceof JsonObject pin ? readPinFrom(pin) : null;
  }

  private static void writePinInto(JsonObject json, Pin pin) {
    json.addProperty(X_KEY, pin.x());
    json.addProperty(Y_KEY, pin.y());
    if (pin.paper() != PinPaper.DEFAULT) {
      json.addProperty(PIN_CLEAR_KEY, pin.paper() == PinPaper.CLEAR);
    }
  }

  private static Pin readPinFrom(JsonObject json) {
    PinPaper paper =
        json.get(PIN_CLEAR_KEY) instanceof JsonPrimitive primitive && primitive.isBoolean()
            ? primitive.getAsBoolean() ? PinPaper.CLEAR : PinPaper.SOLID
            : PinPaper.DEFAULT;
    return new Pin(pinShare(json, X_KEY), pinShare(json, Y_KEY), paper);
  }

  private static int pinShare(JsonObject json, String key) {
    return json.get(key) instanceof JsonPrimitive primitive && primitive.isNumber()
        ? (int) Math.clamp(primitive.getAsDouble(), 0.0, Pin.SPAN)
        : 0;
  }

  static void writeIcon(JsonObject json, String icon) {
    if (!icon.isEmpty()) {
      json.addProperty(ICON_KEY, icon);
    }
  }

  static String readIcon(JsonObject json) {
    return string(json, ICON_KEY);
  }

  static JsonObject writePlace(Place place) {
    JsonObject json = new JsonObject();
    json.addProperty(ID_KEY, place.id());
    json.addProperty(NAME_KEY, place.name());
    json.addProperty(X_KEY, place.x());
    json.addProperty(Y_KEY, place.y());
    json.addProperty(Z_KEY, place.z());
    json.addProperty(DIMENSION_KEY, place.dimension());
    if (!place.icon().isEmpty()) {
      json.addProperty(ICON_KEY, place.icon());
    }
    Dye color = place.color();
    if (color != null) {
      json.addProperty(COLOR_KEY, color.id());
    }
    return json;
  }

  static JsonObject writeCard(Card card) {
    JsonObject json = new JsonObject();
    json.addProperty(TITLE_KEY, card.title());
    json.addProperty(TEXT_KEY, card.text());
    json.addProperty(DONE_KEY, card.done());
    Dye color = card.color();
    if (color != null) {
      json.addProperty(COLOR_KEY, color.id());
    }
    if (!card.icon().isEmpty()) {
      json.addProperty(ICON_KEY, card.icon());
    }
    if (!card.subtasks().isEmpty()) {
      JsonArray subtasks = new JsonArray();
      for (Subtask subtask : card.subtasks()) {
        JsonObject subtaskJson = new JsonObject();
        subtaskJson.addProperty(TEXT_KEY, subtask.text());
        subtaskJson.addProperty(DONE_KEY, subtask.done());
        subtasks.add(subtaskJson);
      }
      json.add(SUBTASKS_KEY, subtasks);
    }
    if (!card.place().isEmpty()) {
      json.addProperty(PLACE_KEY, card.place());
    }
    return json;
  }

  /** A file read: its notebook and the format version it declares (at least 1). */
  public record Parsed(Notebook notebook, int version) {
    /** Written by a later version of the mod: show it, but never save over it. */
    public boolean newer() {
      return version > VERSION;
    }
  }

  /** Reads a file of this version only; any other version is refused. */
  public static Notebook read(String json) throws NotebookFormatException {
    Parsed parsed = parse(json);
    if (parsed.version() != VERSION) {
      throw new NotebookFormatException("unsupported notebook version: " + parsed.version());
    }
    return parsed.notebook();
  }

  /**
   * Reads a file of this or a later version (a later one as far as this version understands it: its
   * unknown fields are ignored, like any other). A version that is not a whole number of at least 1
   * is refused.
   */
  public static Parsed parse(String json) throws NotebookFormatException {
    JsonObject root = parseObject(json);
    JsonElement version = root.get(VERSION_KEY);
    if (!(version instanceof JsonPrimitive primitive)
        || !primitive.isNumber()
        || primitive.getAsDouble() < VERSION
        || primitive.getAsDouble() > Integer.MAX_VALUE
        || primitive.getAsDouble() != Math.rint(primitive.getAsDouble())) {
      throw new NotebookFormatException("unsupported notebook version: " + version);
    }
    List<Board> boards = new ArrayList<>();
    int[] cardsLeft = {NotebookLimits.MAX_CARDS_PER_NOTEBOOK};
    for (JsonElement element : array(root, BOARDS_KEY)) {
      if (boards.size() >= NotebookLimits.MAX_BOARDS) {
        break;
      }
      if (element instanceof JsonObject board) {
        boards.add(readBoard(board, cardsLeft));
      }
    }
    List<NoteBoard> noteBoards = new ArrayList<>();
    int[] notesLeft = {NotebookLimits.MAX_NOTES_PER_NOTEBOOK};
    List<StickyNote> first = readNotes(root, notesLeft);
    if (!first.isEmpty()) {
      noteBoards.add(new NoteBoard(EMPTY_TEXT, EMPTY_TEXT, first));
    }
    for (JsonElement element : array(root, NOTE_BOARDS_KEY)) {
      if (noteBoards.size() >= NotebookLimits.MAX_NOTE_BOARDS) {
        break;
      }
      if (element instanceof JsonObject board) {
        noteBoards.add(
            new NoteBoard(string(board, TITLE_KEY), readIcon(board), readNotes(board, notesLeft)));
      }
    }
    List<Place> places = new ArrayList<>();
    Set<String> ids = new HashSet<>();
    for (JsonElement element : array(root, PLACES_KEY)) {
      if (places.size() >= NotebookLimits.MAX_PLACES) {
        break;
      }
      if (element instanceof JsonObject place) {
        Place read = readPlace(place);
        // A repeated id (a hand-edited file) gets a new one: a link must find one place only.
        places.add(ids.add(read.id()) ? read : read.withId(Place.newId()));
      }
    }
    return new Parsed(
        new Notebook(boards, noteBoards, places, readItemPins(root)),
        (int) primitive.getAsDouble());
  }

  /**
   * The notes under {@code json}'s {@code notes}.
   *
   * @param notebookNotesLeft notes the notebook still takes (one element, decremented)
   */
  private static List<StickyNote> readNotes(JsonObject json, int[] notebookNotesLeft) {
    List<StickyNote> notes = new ArrayList<>();
    for (JsonElement element : array(json, NOTES_KEY)) {
      if (notes.size() >= NotebookLimits.MAX_NOTES || notebookNotesLeft[0] == 0) {
        break;
      }
      if (element instanceof JsonObject note) {
        Dye color = Dye.fromId(string(note, COLOR_KEY));
        notes.add(
            new StickyNote(
                string(note, TEXT_KEY),
                color == null ? StickyNote.DEFAULT_COLOR : color,
                notePosition(note, X_KEY),
                notePosition(note, Y_KEY),
                readPin(note)));
        notebookNotesLeft[0]--;
      }
    }
    return notes;
  }

  static Place readPlace(JsonObject json) {
    return new Place(
        string(json, ID_KEY),
        string(json, NAME_KEY),
        coordinate(json, X_KEY),
        coordinate(json, Y_KEY),
        coordinate(json, Z_KEY),
        string(json, DIMENSION_KEY),
        string(json, ICON_KEY),
        Dye.fromId(string(json, COLOR_KEY)));
  }

  /** A place's x, y or z: a number, clamped to the world border; 0 when missing or not a number. */
  private static int coordinate(JsonObject json, String key) {
    if (json.get(key) instanceof JsonPrimitive primitive && primitive.isNumber()) {
      return (int)
          Math.clamp(
              primitive.getAsDouble(),
              -NotebookLimits.MAX_COORDINATE,
              NotebookLimits.MAX_COORDINATE);
    }
    return 0;
  }

  /**
   * @param notebookCardsLeft cards the notebook still takes (one element, decremented)
   */
  private static Board readBoard(JsonObject json, int[] notebookCardsLeft) {
    List<Column> columns = new ArrayList<>();
    int cardsLeft = NotebookLimits.MAX_CARDS_PER_BOARD;
    for (JsonElement element : array(json, COLUMNS_KEY)) {
      if (columns.size() >= NotebookLimits.MAX_COLUMNS_PER_BOARD) {
        break;
      }
      if (!(element instanceof JsonObject column)) {
        continue;
      }
      List<Card> cards = new ArrayList<>();
      for (JsonElement cardElement : array(column, CARDS_KEY)) {
        if (cardsLeft == 0 || notebookCardsLeft[0] == 0) {
          break;
        }
        if (cardElement instanceof JsonObject card) {
          cards.add(readCard(card).withPin(readPin(card)));
          cardsLeft--;
          notebookCardsLeft[0]--;
        }
      }
      columns.add(new Column(string(column, TITLE_KEY), cards));
    }
    return new Board(string(json, TITLE_KEY), readIcon(json), columns);
  }

  static Card readCard(JsonObject json) {
    return readCard(json, List.of(), subtask -> null);
  }

  /**
   * @param people who the card is given to
   * @param personOf who a subtask's JSON gives it to, or null for nobody
   */
  static Card readCard(
      JsonObject json, List<UUID> people, Function<JsonObject, @Nullable UUID> personOf) {
    List<Subtask> subtasks = new ArrayList<>();
    for (JsonElement element : array(json, SUBTASKS_KEY)) {
      if (subtasks.size() >= NotebookLimits.MAX_SUBTASKS) {
        break;
      }
      if (element instanceof JsonObject entry) {
        Subtask subtask =
            new Subtask(string(entry, TEXT_KEY), bool(entry, DONE_KEY), personOf.apply(entry));
        if (!subtask.text().isEmpty()) {
          subtasks.add(subtask);
        }
      }
    }
    return new Card(
        string(json, TITLE_KEY),
        string(json, TEXT_KEY),
        bool(json, DONE_KEY),
        Dye.fromId(string(json, COLOR_KEY)),
        string(json, ICON_KEY),
        subtasks,
        string(json, PLACE_KEY),
        people);
  }

  /** A note's x or y: a number, clamped to the corkboard; 0 when missing or not a number. */
  private static int notePosition(JsonObject json, String key) {
    if (json.get(key) instanceof JsonPrimitive primitive && primitive.isNumber()) {
      return (int) Math.clamp(primitive.getAsDouble(), 0.0, NotebookLimits.MAX_NOTE_POSITION);
    }
    return 0;
  }

  /**
   * Strict parse (no comments, unquoted names or trailing data), refusing anything not an object.
   */
  static JsonObject parseObject(String json) throws NotebookFormatException {
    try {
      JsonReader reader = new JsonReader(new StringReader(json));
      reader.setStrictness(Strictness.STRICT);
      JsonElement root = ELEMENTS.read(reader);
      if (reader.peek() != JsonToken.END_DOCUMENT) {
        throw new NotebookFormatException("data after the notebook object");
      }
      if (!(root instanceof JsonObject object)) {
        throw new NotebookFormatException("the notebook is not a JSON object");
      }
      return object;
    } catch (IOException | JsonParseException | IllegalStateException exception) {
      throw new NotebookFormatException("not valid JSON: " + exception.getMessage());
    }
  }

  static JsonArray array(JsonObject json, String key) {
    return json.get(key) instanceof JsonArray array ? array : new JsonArray();
  }

  static String string(JsonObject json, String key) {
    return json.get(key) instanceof JsonPrimitive primitive && primitive.isString()
        ? primitive.getAsString()
        : EMPTY_TEXT;
  }

  static boolean bool(JsonObject json, String key) {
    return json.get(key) instanceof JsonPrimitive primitive
        && primitive.isBoolean()
        && primitive.getAsBoolean();
  }
}
