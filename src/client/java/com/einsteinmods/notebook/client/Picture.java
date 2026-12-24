package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.PhotoFiles.Photo;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** What the Screenshots section shows: a screenshot of this computer, or one of a shared album. */
sealed interface Picture {
  /** When it was taken, in this computer's time. */
  LocalDateTime taken();

  /** Its file's name, or its id in the album. */
  String name();

  record Own(Photo photo) implements Picture {
    @Override
    public LocalDateTime taken() {
      return photo.taken();
    }

    @Override
    public String name() {
      return photo.file().getFileName().toString();
    }
  }

  /**
   * @param album the album's id
   */
  record Shared(String album, LivePhoto photo) implements Picture {
    @Override
    public LocalDateTime taken() {
      return LocalDateTime.ofInstant(Instant.ofEpochMilli(photo.taken()), ZoneId.systemDefault());
    }

    @Override
    public String name() {
      return photo.id();
    }
  }
}
