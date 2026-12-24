package com.einsteinmods.notebook.client;

/**
 * What the mod adds to the book and quill screen: vanilla's ({@code BookEditScreenMixin}) or the
 * mod Scribble's ({@code ScribbleBookEditScreenMixin}).
 */
public interface WorkBookScreen {
  /** Whether the book open is a work notebook. */
  boolean notebook$isWorkBook();

  /** Whether the pages written leave room for the work notebook's own. */
  boolean notebook$canConvert();

  /** Saves what is written, as a work notebook or as a plain book. */
  void notebook$saveAs(boolean workBook);

  /** Where the screen's own row of buttons starts. */
  int notebook$controlsY();
}
