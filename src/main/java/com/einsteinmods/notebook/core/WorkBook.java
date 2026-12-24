package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The work notebook: vanilla's own book and quill with one page of its text saying it opens the
 * notebook. No new item, so without the mod it is a plain book and quill with that page written,
 * and with the mod back it is known again.
 *
 * <p>The page is the same in every language and must never change: books in every world have it,
 * and {@code assets/minecraft/items/writable_book.json} compares it whole to choose the item's
 * look.
 */
public final class WorkBook {
  /** At most 14 lines of a book's page, so all of it can be read without the mod. */
  public static final String PAGE =
      "[Handy Notebook]\n\nWork notebook: with the Handy Notebook mod it opens your boards, notes and places."
          + "\n\nCuaderno de trabajo: con el mod Handy Notebook abre tus tableros, notas y lugares.";

  /** The most pages vanilla takes ({@code WritableBookContent#MAX_PAGES}). */
  public static final int MAX_PAGES = 100;

  private WorkBook() {}

  public static boolean isWorkBook(List<String> pages) {
    return pages.contains(PAGE);
  }

  /** Whether {@link #convert} has room for its page. */
  public static boolean canConvert(List<String> pages) {
    return written(pages) < MAX_PAGES;
  }

  /** The book's pages with the work notebook's page first; what was written stays after it. */
  public static List<String> convert(List<String> pages) {
    List<String> converted = new ArrayList<>(pages.subList(0, written(pages)));
    converted.addFirst(PAGE);
    return converted;
  }

  /** The book's pages as they were before {@link #convert}. */
  public static List<String> revert(List<String> pages) {
    List<String> reverted = new ArrayList<>(pages);
    reverted.removeIf(PAGE::equals);
    return reverted;
  }

  /** How many pages there are up to the last with text, as vanilla saves them. */
  private static int written(List<String> pages) {
    int count = pages.size();
    while (count > 0 && pages.get(count - 1).isEmpty()) {
      count--;
    }
    return count;
  }
}
