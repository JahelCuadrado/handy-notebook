package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CardDetailsTest {
  @Test
  void dyesAreReadByTheirVanillaNames() {
    assertEquals(16, Dye.values().length);
    assertSame(Dye.RED, Dye.fromId("red"));
    assertSame(Dye.LIGHT_BLUE, Dye.fromId("light_blue"));
    assertEquals("light_gray", Dye.LIGHT_GRAY.id());
    assertNull(Dye.fromId("Red"));
    assertNull(Dye.fromId(""));
    assertNull(Dye.fromId("teal"));
  }

  @Test
  void showsProgressOfFiveSubtasksWithTwoTicked() {
    List<Subtask> subtasks =
        List.of(
            new Subtask("Wood", true),
            new Subtask("Stone", false),
            new Subtask("Iron", true),
            new Subtask("Gold", false),
            new Subtask("Diamonds", false));
    Card card = new Card("Tools", "", false, Dye.RED, "minecraft:diamond", subtasks);
    assertEquals(2, card.subtasksDone());
    assertEquals(5, card.subtasks().size());
    assertEquals(0, new Card("Plain", "", false).subtasksDone());
  }

  @Test
  void keepsColourIconAndSubtasksWhenTicked() {
    Card card =
        new Card("T", "x", false, Dye.GREEN, "minecraft:stone", List.of(new Subtask("s", true)));
    Card done = card.withDone(true);
    assertEquals(
        new Card("T", "x", true, Dye.GREEN, "minecraft:stone", List.of(new Subtask("s", true))),
        done);
  }

  @Test
  void clampsAndCleansSubtasks() {
    List<Subtask> many = new ArrayList<>();
    for (int index = 0; index < NotebookLimits.MAX_SUBTASKS + 3; index++) {
      many.add(new Subtask("s" + index, false));
    }
    assertEquals(
        NotebookLimits.MAX_SUBTASKS, new Card("T", "", false, null, "", many).subtasks().size());
    assertEquals("a cb", new Subtask(" a\n\u00A7cb ", false).text());
    assertEquals("ab", new Subtask("a\u00A7b", false).text());
    assertEquals(
        NotebookLimits.MAX_SUBTASK_LENGTH,
        new Subtask("x".repeat(NotebookLimits.MAX_SUBTASK_LENGTH * 2), false).text().length());
  }

  @Test
  void dropsBlankSubtasksSoTheCountMatches() {
    Card card =
        new Card(
            "T",
            "",
            false,
            null,
            "",
            List.of(new Subtask(" ", true), new Subtask("Real", true), new Subtask("\n", false)));
    assertEquals(List.of(new Subtask("Real", true)), card.subtasks());
    assertEquals(1, card.subtasksDone());
  }

  @Test
  void aNoteWithoutColourGetsTheDefaultOne() {
    assertSame(StickyNote.DEFAULT_COLOR, new StickyNote("n", null, 0, 0).color());
  }

  @Test
  void cutsWithoutSplittingACharacter() {
    String pickaxe = "a\uD83D\uDD28b"; // a, U+1F528 (two UTF-16 chars), b
    assertEquals("a", NotebookLimits.cut(pickaxe, 2));
    assertEquals("a\uD83D\uDD28", NotebookLimits.cut(pickaxe, 3));
    assertEquals(pickaxe, NotebookLimits.cut(pickaxe, 10));
  }

  @Test
  void keepsOnlyWellFormedItemIds() {
    assertEquals("minecraft:diamond", NotebookLimits.itemId("minecraft:diamond"));
    assertEquals("mod-x:tools/pick.v2", NotebookLimits.itemId("mod-x:tools/pick.v2"));
    for (String bad :
        List.of(
            "",
            "diamond",
            ":diamond",
            "minecraft:",
            "Minecraft:Diamond",
            "mod/x:item",
            "a:b:c",
            "minecraft:dia mond",
            "minecraft:\u00A7diamond",
            "m:" + "x".repeat(NotebookLimits.MAX_ITEM_ID_LENGTH))) {
      assertEquals("", NotebookLimits.itemId(bad), bad);
    }
  }

  @Test
  void cleansNotesAndKeepsThemOnTheCorkboard() {
    StickyNote note = new StickyNote("a\r\nb\u00A7c\t", Dye.PINK, -5, 99_999);
    assertEquals("a\nbc", note.text());
    assertEquals(0, note.x());
    assertEquals(NotebookLimits.MAX_NOTE_POSITION, note.y());
    assertEquals(
        NotebookLimits.MAX_NOTE_TEXT_LENGTH,
        new StickyNote("n".repeat(5000), Dye.PINK, 0, 0).text().length());
  }

  private static Card given(List<UUID> people, Subtask... subtasks) {
    return new Card("T", "", false, null, "", List.of(subtasks), "", people);
  }

  @Test
  void onlyWhatIsNewCountsAsGiven() {
    UUID alex = new UUID(0, 1);
    UUID bea = new UUID(0, 2);
    Card before = given(List.of(alex), new Subtask("Dig", false, bea), new Subtask("Fill", false));

    assertEquals(Set.of(alex, bea), before.newlyGiven(null), "a new card");
    assertEquals(Set.of(), before.newlyGiven(before));
    assertEquals(Set.of(bea), given(List.of(alex, bea)).newlyGiven(before), "the card itself");
    assertEquals(
        Set.of(),
        given(List.of(alex), new Subtask("Fill", false), new Subtask("Dig deep", true, bea))
            .newlyGiven(before),
        "a subtask renamed, ticked and moved");
    assertEquals(
        Set.of(alex, bea),
        given(
                List.of(alex),
                new Subtask("Dig", false, bea),
                new Subtask("Fill", false, bea),
                new Subtask("Light", false, alex))
            .newlyGiven(before),
        "more subtasks, also for who has the card");
    assertEquals(Set.of(), given(List.of()).newlyGiven(before), "taken away");
  }
}
