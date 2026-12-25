package com.einsteinmods.notebook.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The player's own choices about how the notebook looks and works, the same in every world and
 * server (kept in {@link SettingsFile}, never in a notebook file).
 *
 * @param placesLayout list or grid in the Coordinates section
 * @param placesHereOnly whether Coordinates shows only the places of the player's dimension
 * @param liveCursors whether the others' mice show on a live board
 * @param look an open book, the same with dark pages, or vanilla's menus
 * @param autoAlbums the ids of the shared albums every new screenshot goes to without asking
 * @param placesIcon the icon of "My places" (an item id, empty for none)
 * @param photosIcon the icon of "My screenshots"
 * @param pinsShown whether pinned cards and notes show on the game screen
 * @param pinsClear whether the world shows through them, those without a choice of their own
 */
public record Settings(
    PlacesLayout placesLayout,
    boolean placesHereOnly,
    boolean liveCursors,
    Look look,
    List<String> autoAlbums,
    String placesIcon,
    String photosIcon,
    boolean pinsShown,
    boolean pinsClear) {
  /** Most kept; past it the oldest choice is forgotten (and asks again). */
  public static final int MAX_AUTO_ALBUMS = 32;

  public static final Settings DEFAULT =
      new Settings(PlacesLayout.LIST, true, true, Look.BOOK, List.of(), "", "", true, false);

  public Settings {
    autoAlbums = List.copyOf(autoAlbums);
    placesIcon = NotebookLimits.itemId(placesIcon);
    photosIcon = NotebookLimits.itemId(photosIcon);
  }

  public Settings withPlacesLayout(PlacesLayout layout) {
    return new Settings(
        layout,
        placesHereOnly,
        liveCursors,
        look,
        autoAlbums,
        placesIcon,
        photosIcon,
        pinsShown,
        pinsClear);
  }

  public Settings withPlacesHereOnly(boolean hereOnly) {
    return new Settings(
        placesLayout,
        hereOnly,
        liveCursors,
        look,
        autoAlbums,
        placesIcon,
        photosIcon,
        pinsShown,
        pinsClear);
  }

  public Settings withLiveCursors(boolean shown) {
    return new Settings(
        placesLayout,
        placesHereOnly,
        shown,
        look,
        autoAlbums,
        placesIcon,
        photosIcon,
        pinsShown,
        pinsClear);
  }

  public Settings withLook(Look chosen) {
    return new Settings(
        placesLayout,
        placesHereOnly,
        liveCursors,
        chosen,
        autoAlbums,
        placesIcon,
        photosIcon,
        pinsShown,
        pinsClear);
  }

  public Settings withPlacesIcon(String icon) {
    return new Settings(
        placesLayout,
        placesHereOnly,
        liveCursors,
        look,
        autoAlbums,
        icon,
        photosIcon,
        pinsShown,
        pinsClear);
  }

  public Settings withPhotosIcon(String icon) {
    return new Settings(
        placesLayout,
        placesHereOnly,
        liveCursors,
        look,
        autoAlbums,
        placesIcon,
        icon,
        pinsShown,
        pinsClear);
  }

  public Settings withPinsShown(boolean shown) {
    return new Settings(
        placesLayout,
        placesHereOnly,
        liveCursors,
        look,
        autoAlbums,
        placesIcon,
        photosIcon,
        shown,
        pinsClear);
  }

  public Settings withPinsClear(boolean clear) {
    return new Settings(
        placesLayout,
        placesHereOnly,
        liveCursors,
        look,
        autoAlbums,
        placesIcon,
        photosIcon,
        pinsShown,
        clear);
  }

  /** With every new screenshot going to this album, or not. */
  public Settings withAutoAlbum(String album, boolean auto) {
    List<String> next = new ArrayList<>(autoAlbums);
    next.remove(album);
    if (auto) {
      next.add(album);
      if (next.size() > MAX_AUTO_ALBUMS) {
        next.removeFirst();
      }
    }
    return new Settings(
        placesLayout,
        placesHereOnly,
        liveCursors,
        look,
        next,
        placesIcon,
        photosIcon,
        pinsShown,
        pinsClear);
  }
}
