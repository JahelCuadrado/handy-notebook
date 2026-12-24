package com.einsteinmods.notebook.core;

/** A notebook file that cannot be read: not strict JSON, not an object, or another version. */
public final class NotebookFormatException extends Exception {
  public NotebookFormatException(String message) {
    super(message);
  }
}
