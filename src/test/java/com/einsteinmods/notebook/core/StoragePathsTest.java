package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class StoragePathsTest {
  private static String name(String address) {
    return StoragePaths.serverFileName(address, false).orElseThrow();
  }

  private static String lanName(String address) {
    return StoragePaths.serverFileName(address, true).orElseThrow();
  }

  @Test
  void keepsOnlySafeCharacters() {
    assertEquals("play.example.com.json", name("Play.Example.com"));
    assertEquals("mc.example.com_25570.json", name("mc.example.com:25570"));
    assertEquals("_2001_db8__1_.json", name("[2001:db8::1]"));
    assertEquals(".._.._etc_passwd.json", name("../../etc/passwd"));
    assertEquals("a_b_c.json", name("a\\b c"));
    assertEquals("caf_.json", name("café"));
  }

  @Test
  void dropsTheDefaultPortAndBlankSpace() {
    assertEquals(name("play.example.com"), name("  play.example.com:25565 "));
  }

  @Test
  void blankAddressHasNoFile() {
    assertEquals(Optional.empty(), StoragePaths.serverFileName("   ", false));
    assertEquals(Optional.empty(), StoragePaths.serverFileName("", true));
  }

  @Test
  void lanGamesDropTheirRandomPort() {
    assertEquals("192.168.1.20.json", lanName("192.168.1.20:51234"));
    assertEquals(lanName("192.168.1.20:40000"), lanName("192.168.1.20:51234"));
    assertEquals("_fe80__1_.json", lanName("[fe80::1]:51234"));
    assertEquals("fe80__1.json", lanName("fe80::1"));
    // Other servers keep a non-default port: it may be another server on the same host.
    assertEquals("192.168.1.20_51234.json", name("192.168.1.20:51234"));
  }

  @Test
  void cutNamesEndWithAHashOfTheWholeAddress() {
    String first = name("a".repeat(100) + ".one.example.com");
    String second = name("a".repeat(100) + ".two.example.com");
    assertEquals(StoragePaths.MAX_NAME_LENGTH + ".json".length(), first.length());
    assertNotEquals(first, second);
    assertTrue(first.matches("a+-[0-9a-f]{8}\\.json"), first);
    assertEquals(first, name("A".repeat(100) + ".ONE.example.com"));
  }

  @Test
  void windowsDeviceNamesGetAPrefix() {
    assertEquals("_con.json", name("CON"));
    assertEquals("_nul.example.json", name("nul.example"));
    assertEquals("_com1.json", name("com1"));
    assertEquals("_lpt9.lan.json", name("LPT9.lan"));
    assertEquals("console.json", name("console"));
    assertEquals("com10.json", name("com10"));
  }
}
