package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LivePhoto;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.PhotoFiles.Photo;
import com.mojang.blaze3d.platform.InputConstants;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * One screenshot as big as the page allows, with its date; the arrows at its sides, or the arrow
 * keys, go to the newer and the older one. One of the player's own can be added to a shared album;
 * one of an album can be deleted from it by who may edit it.
 */
public final class PhotoScreen extends PaperScreen {
  static final Component UNREADABLE = Component.translatable("notebook.photo.unreadable");
  private static final Component LOADING = Component.translatable("notebook.photo.loading");
  private static final Component PREVIOUS = Component.translatable("notebook.photo.previous");
  private static final Component NEXT = Component.translatable("notebook.photo.next");
  private static final Component LEFT_ARROW = Component.literal("←");
  private static final Component RIGHT_ARROW = Component.literal("→");
  private static final int MARGIN = 8;
  private static final int BUTTON_HEIGHT = 20;
  private static final int BACK_WIDTH = 150;
  private static final int MAX_ROW_WIDTH = 300;
  private static final Component ADD = Component.translatable("notebook.album.add");
  private static final Component DELETE = Component.translatable("notebook.album.delete");

  /** The side of an arrow button: square, its text is only a glyph. */
  private static final int ARROW = 20;

  private static final int TITLE_Y = 9;
  private static final int TOP = 22;
  private static final int GAP = 6;
  private static final int FRAME = 4;

  private final @Nullable Screen back;
  private final LiveClient live;
  private final Photos photos;
  private final List<Picture> list;

  /** Already added to an album from here. */
  private final Set<Picture> added = new HashSet<>();

  private int index;
  private Component caption = Component.empty();

  /**
   * @param back the screen shown again after it, or null for the game
   */
  PhotoScreen(
      @Nullable Screen back, LiveClient live, Photos photos, List<Picture> list, int index) {
    super(Component.translatable("notebook.section.photos"));
    this.back = back;
    this.live = live;
    this.photos = photos;
    this.list = list;
    this.index = index;
  }

  /**
   * When a photo was taken, as the game's language writes it, after who added it to an album.
   *
   * @param shared how long the date of an album's photo is
   */
  static String caption(Picture photo, FormatStyle shared) {
    String language = Minecraft.getInstance().getLanguageManager().getSelected();
    Locale locale = Locale.forLanguageTag(language.replace('_', '-'));
    return switch (photo) {
      case Picture.Own own ->
          DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
              .withLocale(locale)
              .format(own.taken());
      case Picture.Shared(String album, LivePhoto each) ->
          each.author()
              + " · "
              + DateTimeFormatter.ofLocalizedDate(shared).withLocale(locale).format(photo.taken());
    };
  }

  @Override
  protected void init() {
    int y = height - MARGIN - BUTTON_HEIGHT;
    int arrowY = TOP + (y - GAP - TOP - ARROW) / 2;
    Button previous =
        addRenderableWidget(
            PaperButton.builder(LEFT_ARROW, button -> show(index - 1))
                .bounds(MARGIN, arrowY, ARROW, ARROW)
                .tooltip(Tooltip.create(PREVIOUS))
                .build());
    previous.active = index > 0;
    Button next =
        addRenderableWidget(
            PaperButton.builder(RIGHT_ARROW, button -> show(index + 1))
                .bounds(width - MARGIN - ARROW, arrowY, ARROW, ARROW)
                .tooltip(Tooltip.create(NEXT))
                .build());
    next.active = index < list.size() - 1;
    addBottomButtons(y);
    caption = Component.literal(caption(list.get(index), FormatStyle.MEDIUM));
    int scale = minecraft.getWindow().getGuiScale();
    photos.open(minecraft, list.get(index), roomWidth() * scale, roomHeight() * scale);
  }

  /** Back and, before it, what this player can do with the photo. */
  private void addBottomButtons(int y) {
    Component text = null;
    Runnable action = () -> {};
    switch (list.get(index)) {
      case Picture.Own(Photo photo) -> {
        if (!live.albums().open().isEmpty()) {
          text = ADD;
          action = () -> addToAlbum(photo);
        }
      }
      case Picture.Shared shared -> {
        LiveUpdate.Entry album = live.selectedEntry(LiveKind.PHOTOS);
        if (album != null && album.board().equals(shared.album()) && album.role().canEdit()) {
          text = DELETE;
          action = () -> confirmDelete(shared, album.title());
        }
      }
    }
    int panel = text == null ? BACK_WIDTH : Math.min(width - MARGIN * 2, MAX_ROW_WIDTH);
    int left = (width - panel) / 2;
    if (text == null) {
      addBack(left, y, panel);
      return;
    }
    ButtonRow row = new ButtonRow(font, left, panel, text, CommonComponents.GUI_BACK);
    Runnable pressed = action;
    Button first =
        addRenderableWidget(
            PaperButton.builder(text, button -> pressed.run())
                .bounds(row.x(0), y, row.width(0), BUTTON_HEIGHT)
                .build());
    first.active = !added.contains(list.get(index));
    addBack(row.x(1), y, row.width(1));
  }

  private void addBack(int x, int y, int room) {
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_BACK, button -> onClose())
            .bounds(x, y, room, BUTTON_HEIGHT)
            .build());
  }

  /** To the album chosen, asked even when there is only one: the player sees where it goes. */
  private void addToAlbum(Photo photo) {
    List<LiveUpdate.Entry> albums = live.albums().open();
    if (!albums.isEmpty()) {
      minecraft.gui.setScreen(new AlbumPickerScreen(this, albums, album -> send(album, photo)));
    }
  }

  private void send(LiveUpdate.Entry album, Photo photo) {
    added.add(new Picture.Own(photo));
    live.albums().add(minecraft, album.board(), photo);
  }

  private void confirmDelete(Picture.Shared shared, String album) {
    minecraft.gui.setScreen(
        new PaperConfirmScreen(
            confirmed -> {
              if (confirmed) {
                live.change(shared.album(), new BoardChange.DeletePhoto(shared.photo().id()));
              }
              minecraft.gui.setScreen(confirmed ? back : this);
            },
            Component.translatable("notebook.album.delete.title"),
            Component.translatable("notebook.album.delete.message", album)));
  }

  private int roomWidth() {
    return Math.max(1, width - (MARGIN + ARROW + GAP + FRAME) * 2);
  }

  private int roomHeight() {
    return Math.max(1, height - MARGIN - BUTTON_HEIGHT - GAP - TOP - FRAME * 2);
  }

  private void show(int next) {
    if (next >= 0 && next < list.size()) {
      index = next;
      rebuildWidgets();
    }
  }

  @Override
  public boolean keyPressed(KeyEvent event) {
    if (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT) {
      show(event.key() == InputConstants.KEY_LEFT ? index - 1 : index + 1);
      return true;
    }
    return super.keyPressed(event);
  }

  /** A button that shows another photo rebuilds them all: see {@link CardEditScreen}. */
  @Override
  public void setFocused(@Nullable GuiEventListener focused) {
    if (focused == null || children().contains(focused)) {
      super.setFocused(focused);
    }
  }

  @Override
  public void onClose() {
    minecraft.gui.setScreen(back);
  }

  @Override
  public void removed() {
    photos.closeOpen();
  }

  @Override
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    BookLook.centred(graphics, font, caption, width / 2, TITLE_Y, BookLook.titleInk());
    int middleY = TOP + FRAME + roomHeight() / 2;
    DynamicTexture texture = photos.opened();
    if (texture == null) {
      BookLook.centred(
          graphics,
          font,
          photos.openFailed() ? UNREADABLE : LOADING,
          width / 2,
          middleY,
          BookLook.fadedInk());
      return;
    }
    int scale = minecraft.getWindow().getGuiScale();
    int photoWidth = Math.max(1, texture.getTexture().getWidth(0) / scale);
    int photoHeight = Math.max(1, texture.getTexture().getHeight(0) / scale);
    int left = (width - photoWidth) / 2;
    int top = middleY - photoHeight / 2;
    BookLook.slip(
        graphics,
        left - FRAME,
        top - FRAME,
        left + photoWidth + FRAME,
        top + photoHeight + FRAME,
        index,
        false);
    graphics.blit(
        texture.getTextureView(),
        texture.getSampler(),
        left,
        top,
        left + photoWidth,
        top + photoHeight,
        0,
        1,
        0,
        1);
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** Whether the picture is there. */
  public boolean loaded() {
    return photos.opened() != null;
  }

  /** The name of the file shown, or its id in the album. */
  public String shownName() {
    return list.get(index).name();
  }
}
