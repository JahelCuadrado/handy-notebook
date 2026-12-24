package com.einsteinmods.notebook.core;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Where a notebook lives: one file per player in the world's {@code data} folder ({@link
 * #playerFile}), so it travels with the world and is each player's own whoever hosts it; or, on a
 * server without Notebook, one file per server address under {@value #SERVERS_FOLDER} in the game
 * folder. The player's own {@link Settings}, the same in every world, are {@value #SETTINGS_FILE}
 * in the game folder.
 */
public final class StoragePaths {
  /** The world's only notebook before there was one per player; whoever opens it first keeps it. */
  public static final String OLD_WORLD_FILE_NAME = "notebook.json";

  /** Changes a server did not get to save before the connection was lost, in the game folder. */
  public static final String UNSENT_FOLDER = "notebook/unsent";

  private static final String PLAYERS_FOLDER = "notebook/players";
  public static final String SERVERS_FOLDER = "notebook/servers";
  public static final String SETTINGS_FILE = "notebook/settings.json";

  /** Longest file name made from an address, before the extension. */
  public static final int MAX_NAME_LENGTH = 64;

  /** Hex digits of the address hash added to a name that had to be cut. */
  private static final int HASH_DIGITS = 8;

  private static final String EXTENSION = ".json";
  private static final String DEFAULT_PORT_SUFFIX = ":25565";
  private static final String HASH_SEPARATOR = "-";
  private static final char REPLACEMENT = '_';
  private static final char PORT_SEPARATOR = ':';
  private static final char IPV6_END = ']';
  private static final char EXTENSION_DOT = '.';
  private static final String RESERVED_PREFIX = "_";

  /** Windows device names, refused as a file name with any extension. */
  private static final Set<String> WINDOWS_RESERVED =
      Set.of(
          "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6", "com7",
          "com8", "com9", "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

  private StoragePaths() {}

  /**
   * A player's own notebook in a world.
   *
   * @param dataFolder the world's {@code data} folder
   */
  public static Path playerFile(Path dataFolder, UUID player) {
    return dataFolder.resolve(PLAYERS_FOLDER).resolve(player + EXTENSION);
  }

  /**
   * The file name for a server, or empty when its address is blank (such a notebook cannot be told
   * apart from another one, so it is not saved).
   *
   * <p>The key is the address, lower case, without the default port. A LAN game also drops its
   * port: the host picks a new one each time the world is opened to LAN. Then, whitelist-first,
   * every character outside {@code [a-z0-9._-]} becomes {@code _}; a key longer than {@link
   * #MAX_NAME_LENGTH} is cut and ends with a hash of the whole key, so two long addresses never
   * share a file; a Windows device name ({@code con}, {@code nul}, {@code com1}…, also before a
   * dot) gets a {@code _} in front. The result can never name another folder.
   *
   * @param lan whether the address is a LAN game found on the local network
   */
  public static Optional<String> serverFileName(String address, boolean lan) {
    String key = address.strip().toLowerCase(Locale.ROOT);
    if (key.endsWith(DEFAULT_PORT_SUFFIX)) {
      key = key.substring(0, key.length() - DEFAULT_PORT_SUFFIX.length());
    }
    if (lan) {
      key = withoutPort(key);
    }
    if (key.isEmpty()) {
      return Optional.empty();
    }
    StringBuilder clean = new StringBuilder(key.length());
    for (int index = 0; index < key.length(); index++) {
      char character = key.charAt(index);
      clean.append(isAllowed(character) ? character : REPLACEMENT);
    }
    String name = clean.toString();
    if (name.length() > MAX_NAME_LENGTH) {
      String hash = HASH_SEPARATOR + hash(key);
      name = name.substring(0, MAX_NAME_LENGTH - hash.length()) + hash;
    }
    int dot = name.indexOf(EXTENSION_DOT);
    if (WINDOWS_RESERVED.contains(dot < 0 ? name : name.substring(0, dot))) {
      name = RESERVED_PREFIX + name;
    }
    return Optional.of(name + EXTENSION);
  }

  /**
   * {@code host:port} without {@code :port} (only digits count as a port). A bare IPv6 address
   * (several colons, no brackets) has no port; a bracketed one keeps its brackets.
   */
  private static String withoutPort(String address) {
    int colon = address.lastIndexOf(PORT_SEPARATOR);
    if (colon <= 0 || colon == address.length() - 1) {
      return address;
    }
    boolean bracketed = address.lastIndexOf(IPV6_END) == colon - 1;
    if (!bracketed && address.indexOf(PORT_SEPARATOR) != colon) {
      return address;
    }
    for (int index = colon + 1; index < address.length(); index++) {
      if (!Character.isDigit(address.charAt(index))) {
        return address;
      }
    }
    return address.substring(0, colon);
  }

  private static String hash(String key) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest).substring(0, HASH_DIGITS);
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("every Java runtime has SHA-256", missing);
    }
  }

  private static boolean isAllowed(char character) {
    return (character >= 'a' && character <= 'z')
        || (character >= '0' && character <= '9')
        || character == '.'
        || character == '_'
        || character == '-';
  }
}
