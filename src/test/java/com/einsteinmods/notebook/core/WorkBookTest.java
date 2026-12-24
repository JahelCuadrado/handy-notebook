package com.einsteinmods.notebook.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class WorkBookTest {
  @Test
  void keepsWhatWasWritten() {
    List<String> written = List.of("Iron", "", "Gold");
    List<String> converted = WorkBook.convert(written);
    assertEquals(List.of(WorkBook.PAGE, "Iron", "", "Gold"), converted);
    assertTrue(WorkBook.isWorkBook(converted));
    assertFalse(WorkBook.isWorkBook(written));
    assertEquals(written, WorkBook.revert(converted));
  }

  @Test
  void dropsTheEmptyPagesAtTheEnd() {
    assertEquals(List.of(WorkBook.PAGE), WorkBook.convert(List.of("", "")));
  }

  @Test
  void needsRoomForItsPage() {
    assertTrue(WorkBook.canConvert(Collections.nCopies(WorkBook.MAX_PAGES - 1, "x")));
    assertFalse(WorkBook.canConvert(Collections.nCopies(WorkBook.MAX_PAGES, "x")));
    assertTrue(WorkBook.canConvert(Collections.nCopies(WorkBook.MAX_PAGES, "")));
  }

  /** Books in every world have this page: changing it would turn them back into plain ones. */
  @Test
  void theItemsLookComparesTheSamePage() throws IOException {
    try (Reader file =
        new InputStreamReader(
            Objects.requireNonNull(
                WorkBookTest.class.getResourceAsStream(
                    "/assets/minecraft/items/writable_book.json")),
            StandardCharsets.UTF_8)) {
      assertEquals(
          WorkBook.PAGE,
          JsonParser.parseReader(file)
              .getAsJsonObject()
              .getAsJsonObject("model")
              .getAsJsonObject("value")
              .getAsJsonObject("pages")
              .getAsJsonArray("contains")
              .get(0)
              .getAsString());
    }
  }
}
