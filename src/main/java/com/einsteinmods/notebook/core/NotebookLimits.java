package com.einsteinmods.notebook.core;

import java.util.OptionalInt;

/**
 * Hard limits of a notebook, applied everywhere text or items enter it: typed in the editor, read
 * from the file (clamped, never rejected) and received from another player ({@code SharedContent}).
 * They keep the file small and every screen fast (a board's layout is rebuilt on each change).
 */
public final class NotebookLimits {
  public static final int MAX_BOARDS = 32;
  public static final int MAX_COLUMNS_PER_BOARD = 64;
  public static final int MAX_CARDS_PER_BOARD = 500;

  /** All boards together: 32 full boards would make a 30 MB file. */
  public static final int MAX_CARDS_PER_NOTEBOOK = 2000;

  /** Board, column and card titles, in UTF-16 chars (what vanilla's text boxes count). */
  public static final int MAX_TITLE_LENGTH = 64;

  /** A card's text, in UTF-16 chars, line breaks included. */
  public static final int MAX_TEXT_LENGTH = 2000;

  public static final int MAX_SUBTASKS = 50;

  /** A subtask's text, in UTF-16 chars (one line). */
  public static final int MAX_SUBTASK_LENGTH = 100;

  /** Sticky notes on each corkboard. */
  public static final int MAX_NOTES = 500;

  /** Corkboards per notebook. */
  public static final int MAX_NOTE_BOARDS = 32;

  /** Notes in all corkboards together. */
  public static final int MAX_NOTES_PER_NOTEBOOK = 2000;

  /** A sticky note's text, in UTF-16 chars, line breaks included. */
  public static final int MAX_NOTE_TEXT_LENGTH = 1000;

  /** Farthest a note's corner may sit from the corkboard's top-left, in pixels, on each axis. */
  public static final int MAX_NOTE_POSITION = 4000;

  /** An icon's item id or a place's dimension id; vanilla's longest is under 50. */
  public static final int MAX_ITEM_ID_LENGTH = 128;

  /** Places of the Coordinates section. */
  public static final int MAX_PLACES = 500;

  /**
   * Farthest a place may sit from 0 on any axis: vanilla's world border limit ({@code
   * Level.MAX_LEVEL_SIZE}).
   */
  public static final int MAX_COORDINATE = 30_000_000;

  /** Longest coordinate typed: a sign and eight digits ({@code -30000000}). */
  public static final int MAX_COORDINATE_LENGTH = 9;

  private static final int MAX_COORDINATE_DIGITS = MAX_COORDINATE_LENGTH - 1;

  /** A place's id: a random UUID's 36 characters ({@link Place#newId}). */
  public static final int MAX_PLACE_ID_LENGTH = 36;

  /**
   * Largest content one share may carry, in bytes of its compact JSON ({@code SharedContent}): a
   * card, a note or a place is a few KB at most; a big board may not fit and is refused before it
   * is sent.
   */
  public static final int MAX_SHARE_BYTES = 64 * 1024;

  /** Most players one share names (more than any server's player list shows). */
  public static final int MAX_SHARE_RECIPIENTS = 1024;

  /** Shares one player may send per {@link #SHARE_WINDOW_MILLIS}. */
  public static final int MAX_SHARES_PER_WINDOW = 5;

  /** The window of {@link #MAX_SHARES_PER_WINDOW}: one minute. */
  public static final long SHARE_WINDOW_MILLIS = 60_000L;

  /**
   * The largest notebook a server keeps for a player, as JSON. A thousand cards with 500 characters
   * each take about 0.6 MB.
   */
  public static final int MAX_NOTEBOOK_BYTES = 4 * 1024 * 1024;

  /** Times a player may ask for or save their notebook per window: far over what clicking needs. */
  public static final int MAX_NOTEBOOK_REQUESTS = 100;

  /** How often a player may ask which structure they are in. */
  public static final int MAX_LANDMARK_REQUESTS = 20;

  public static final long LANDMARK_REQUEST_WINDOW_MILLIS = 10_000L;

  public static final long NOTEBOOK_REQUEST_WINDOW_MILLIS = 10_000L;

  /**
   * Largest live board, in bytes of its JSON ({@code LiveJson}): what is sent when someone opens
   * it. A full board (500 cards with a title, two lines of text and, on every other one, 5 to 10
   * subtasks) measures 182 KB, so 512 KB leaves room for much longer texts; the theoretical worst
   * (500 cards of 2000 characters and 50 subtasks) would be several MB per opening.
   */
  public static final int MAX_LIVE_BOARD_BYTES = 512 * 1024;

  /** Live boards one player may own at once (a private notebook has at most 32 boards). */
  public static final int MAX_LIVE_BOARDS_PER_OWNER = 8;

  /** Live boards of one server: 64 full ones are 32 MB in memory and in the world's save. */
  public static final int MAX_LIVE_BOARDS = 64;

  /** Players on one live board besides its owner, invited ones included. */
  public static final int MAX_LIVE_MEMBERS = 32;

  /** People one card is given to: everyone on its board. */
  public static final int MAX_CARD_PEOPLE = MAX_LIVE_MEMBERS + 1;

  /**
   * Largest live board message without its board, in bytes: a card at every limit written with the
   * longest escapes, its place and the ids around them take under 48 KB.
   */
  public static final int MAX_LIVE_MESSAGE_BYTES = 64 * 1024;

  /** Longest side of a shared album's picture, in pixels: screenshots are shrunk to it. */
  public static final int MAX_PHOTO_SIDE = 1280;

  /** Largest picture of a shared album, as JPEG; one of {@link #MAX_PHOTO_SIDE} takes 134 KB. */
  public static final int MAX_PHOTO_BYTES = 256 * 1024;

  /** Pictures of one shared album. */
  public static final int MAX_PHOTOS_PER_ALBUM = 200;

  /** Pictures of all the shared albums of a server: about 130 MB of the world's folder. */
  public static final int MAX_PHOTOS_PER_SERVER = 1000;

  private static final char LINE_BREAK = '\n';
  private static final char CARRIAGE_RETURN = '\r';
  private static final char SPACE = ' ';

  /** Starts a vanilla formatting code (colours, obfuscated text): never kept in typed text. */
  private static final char SECTION_SIGN = '\u00A7';

  private static final int DECIMAL = 10;
  private static final char NAMESPACE_SEPARATOR = ':';
  private static final String NO_ITEM = "";
  private static final String NO_PLACE = "";

  private NotebookLimits() {}

  /**
   * A one-line title: control characters (line breaks included) become spaces, section signs
   * ({@code §}, formatting codes) are dropped, the ends are trimmed, and it is cut to {@link
   * #MAX_TITLE_LENGTH} without splitting a surrogate pair.
   */
  public static String title(String raw) {
    return line(raw, MAX_TITLE_LENGTH);
  }

  /** A subtask's text: cleaned like {@link #title}, cut to {@link #MAX_SUBTASK_LENGTH}. */
  public static String subtask(String raw) {
    return line(raw, MAX_SUBTASK_LENGTH);
  }

  private static String line(String raw, int maxLength) {
    StringBuilder clean = new StringBuilder(Math.min(raw.length(), maxLength * 2));
    for (int index = 0; index < raw.length(); index++) {
      char character = raw.charAt(index);
      if (character != SECTION_SIGN) {
        clean.append(Character.isISOControl(character) ? SPACE : character);
      }
    }
    return cut(clean.toString().strip(), maxLength);
  }

  /**
   * A multi-line text: Windows and old Mac line breaks become {@code \n}, other control characters
   * (tabs included) and section signs ({@code §}) are dropped, trailing blank space is trimmed, and
   * it is cut to {@link #MAX_TEXT_LENGTH} without splitting a surrogate pair.
   */
  public static String text(String raw) {
    return lines(raw, MAX_TEXT_LENGTH);
  }

  /** A sticky note's text: cleaned like {@link #text}, cut to {@link #MAX_NOTE_TEXT_LENGTH}. */
  public static String noteText(String raw) {
    return lines(raw, MAX_NOTE_TEXT_LENGTH);
  }

  /** A note's x or y kept between 0 and {@link #MAX_NOTE_POSITION}. */
  public static int notePosition(int raw) {
    return Math.clamp(raw, 0, MAX_NOTE_POSITION);
  }

  /**
   * An item id as {@code namespace:path} with only the characters vanilla allows ({@code a-z 0-9 _
   * . -}, and {@code /} in the path), at most {@link #MAX_ITEM_ID_LENGTH} long; anything else is
   * empty (no icon). Whether the item exists is the game's business: an unknown id shows no icon.
   */
  public static String itemId(String raw) {
    return resourceId(raw);
  }

  /**
   * A dimension id ({@code minecraft:the_nether}, or a modded one), checked like {@link #itemId};
   * anything else is empty.
   */
  public static String dimensionId(String raw) {
    return resourceId(raw);
  }

  /** A coordinate kept within {@link #MAX_COORDINATE} of 0. */
  public static int coordinate(long raw) {
    return Math.clamp(raw, -MAX_COORDINATE, MAX_COORDINATE);
  }

  /**
   * A typed coordinate: an optional {@code -} then 1 to {@value #MAX_COORDINATE_DIGITS} digits
   * (spaces around are ignored), at most {@link #MAX_COORDINATE} from 0; anything else (letters,
   * decimals, {@code +}, more digits, beyond the border) is empty, so the editor shows it as wrong
   * instead of silently changing it.
   */
  public static OptionalInt typedCoordinate(String raw) {
    String typed = raw.strip();
    int start = typed.startsWith("-") ? 1 : 0;
    int digits = typed.length() - start;
    if (digits == 0 || digits > MAX_COORDINATE_DIGITS) {
      return OptionalInt.empty();
    }
    long value = 0;
    for (int index = start; index < typed.length(); index++) {
      char digit = typed.charAt(index);
      if (digit < '0' || digit > '9') {
        return OptionalInt.empty();
      }
      value = value * DECIMAL + (digit - '0');
    }
    return value > MAX_COORDINATE
        ? OptionalInt.empty()
        : OptionalInt.of((int) (start == 1 ? -value : value));
  }

  /**
   * A place id: 1 to {@link #MAX_PLACE_ID_LENGTH} characters of {@code a-z 0-9 -}; anything else is
   * empty (no place).
   */
  public static String placeId(String raw) {
    if (raw.isEmpty() || raw.length() > MAX_PLACE_ID_LENGTH) {
      return NO_PLACE;
    }
    for (int index = 0; index < raw.length(); index++) {
      char character = raw.charAt(index);
      boolean allowed =
          (character >= 'a' && character <= 'z')
              || (character >= '0' && character <= '9')
              || character == '-';
      if (!allowed) {
        return NO_PLACE;
      }
    }
    return raw;
  }

  private static String resourceId(String raw) {
    int separator = raw.indexOf(NAMESPACE_SEPARATOR);
    if (raw.length() > MAX_ITEM_ID_LENGTH || separator <= 0 || separator == raw.length() - 1) {
      return NO_ITEM;
    }
    for (int index = 0; index < raw.length(); index++) {
      char character = raw.charAt(index);
      boolean allowed =
          (character >= 'a' && character <= 'z')
              || (character >= '0' && character <= '9')
              || character == '_'
              || character == '.'
              || character == '-'
              || (character == '/' && index > separator)
              || index == separator;
      if (!allowed) {
        return NO_ITEM;
      }
    }
    return raw;
  }

  private static String lines(String raw, int maxLength) {
    StringBuilder clean = new StringBuilder(Math.min(raw.length(), maxLength + 1));
    for (int index = 0; index < raw.length(); index++) {
      char character = raw.charAt(index);
      if (character == CARRIAGE_RETURN) {
        clean.append(LINE_BREAK);
        if (index + 1 < raw.length() && raw.charAt(index + 1) == LINE_BREAK) {
          index++;
        }
      } else if (character == LINE_BREAK
          || (character != SECTION_SIGN && !Character.isISOControl(character))) {
        clean.append(character);
      }
    }
    return cut(clean.toString().stripTrailing(), maxLength);
  }

  /**
   * The first {@code maxLength} UTF-16 chars of {@code text} (all of it when shorter), one fewer
   * when the last would be the first half of a surrogate pair: never splits a character.
   */
  public static String cut(String text, int maxLength) {
    if (text.length() <= maxLength) {
      return text;
    }
    int end = Character.isHighSurrogate(text.charAt(maxLength - 1)) ? maxLength - 1 : maxLength;
    return text.substring(0, end);
  }
}
