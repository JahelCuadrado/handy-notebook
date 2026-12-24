package com.einsteinmods.notebook.core;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** What a player may do on a live board. */
public enum LiveRole {
  /** Only look at it. */
  VIEW,
  /** Look at it and change it. */
  EDIT,
  /** Change it, and invite, remove and set the permission of the others, and stop sharing it. */
  OWNER;

  private static final LiveRole[] ALL = values();

  private final String id = name().toLowerCase(Locale.ROOT);

  /** The stored and sent name. */
  public String id() {
    return id;
  }

  public boolean canEdit() {
    return this != VIEW;
  }

  static @Nullable LiveRole fromId(String id) {
    for (LiveRole role : ALL) {
      if (role.id.equals(id)) {
        return role;
      }
    }
    return null;
  }

  /** The permission a guest may have: anything but {@link #EDIT} (or unreadable) only looks. */
  static LiveRole guest(String id) {
    return fromId(id) == EDIT ? EDIT : VIEW;
  }
}
