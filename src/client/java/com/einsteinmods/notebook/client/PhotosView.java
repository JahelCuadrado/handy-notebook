package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.ScrollRange;
import com.einsteinmods.notebook.core.TileGrid;
import com.mojang.blaze3d.Blaze3D;
import java.time.format.FormatStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The Screenshots section: the pictures in the game's {@code screenshots} folder, newest first, as
 * photos on paper with their date. Clicking one opens it ({@link PhotoScreen}); a button opens the
 * folder. Nothing here changes a file.
 *
 * <p>With a shared album chosen in the sidebar, its pictures instead, signed by who added each.
 *
 * <p>Cost: a frame draws only the photos in view, and asks {@link Photos} for the ones it has not
 * loaded. A date is laid out the first time its photo is seen.
 */
final class PhotosView implements SectionView {
  private static final int MARGIN = 6;
  private static final int TILE_MIN_WIDTH = 104;
  private static final int TILE_GAP = 6;
  private static final int PADDING = 4;
  private static final int GLYPH_HEIGHT = 8;
  private static final int CAPTION_HEIGHT = GLYPH_HEIGHT + PADDING * 2;
  private static final int SHAPE_WIDTH = 16;
  private static final int SHAPE_HEIGHT = 9;
  private static final int SCROLL_STEP = 24;
  private static final int SCROLL_BAR_THICKNESS = 2;
  private static final int NONE = -1;

  private static final Component OPEN_FOLDER = Component.translatable("notebook.photo.folder");
  private static final Component LOADING = Component.translatable("notebook.photo.loading");

  private static final Component AUTO_ON = Component.translatable("notebook.album.auto.on");
  private static final Component AUTO_OFF = Component.translatable("notebook.album.auto.off");
  private static final Component AUTO_HINT = Component.translatable("notebook.album.auto.hint");

  private final NotebookScreen screen;
  private final LiveClient live;
  private final Photos photos;
  private final Font font;

  private List<Picture> list = List.of();

  /** The album the list was made from; null for the player's own screenshots. */
  private @Nullable LiveContent album;

  private @Nullable FormattedCharSequence[] captions = new FormattedCharSequence[0];
  private int[] captionWidths = new int[0];
  private int version = NONE;
  private int scroll;

  private @Nullable Button folderButton;
  private @Nullable Button shareButton;
  private int areaLeft;
  private int areaRight;
  private int areaBottom;
  private int barBottom = NotebookScreen.TOP_BAR_HEIGHT;
  private int photoWidth = SHAPE_WIDTH;
  private int photoHeight = SHAPE_HEIGHT;
  private TileGrid grid = TileGrid.fit(TILE_MIN_WIDTH, TILE_MIN_WIDTH, SHAPE_HEIGHT, TILE_GAP);

  PhotosView(NotebookScreen screen, LiveClient live, Photos photos, Font font) {
    this.screen = screen;
    this.live = live;
    this.photos = photos;
    this.font = font;
  }

  @Override
  public void init(int left, int right, int bottom) {
    Minecraft minecraft = Minecraft.getInstance();
    areaLeft = left;
    areaRight = right;
    areaBottom = bottom - MARGIN;
    Toolbar toolbar = new Toolbar(font);
    LiveUpdate.Entry entry = live.selectedEntry(LiveKind.PHOTOS);
    folderButton = null;
    shareButton = null;
    if (entry != null) {
      shareButton = LiveActions.add(toolbar, screen, live, entry);
      if (entry.role().canEdit()) {
        addAutoSwitch(minecraft, toolbar, entry.board());
      }
    } else {
      folderButton =
          toolbar.add(
              screen.addButton(
                  PaperButton.builder(
                          OPEN_FOLDER, button -> Blaze3D.openPath(Photos.folder(minecraft)))
                      .size(0, Toolbar.BUTTON_HEIGHT)
                      .build()));
    }
    barBottom = toolbar.layOut(left, right, 0);
    // The scroll bar has its own room, so that it never covers a photo.
    int room = areaRight - areaLeft - SCROLL_BAR_THICKNESS - PADDING;
    int tileWidth = TileGrid.fit(room, TILE_MIN_WIDTH, SHAPE_HEIGHT, TILE_GAP).tileWidth();
    photoWidth = tileWidth - PADDING * 2;
    photoHeight = photoWidth * SHAPE_HEIGHT / SHAPE_WIDTH;
    grid = TileGrid.fit(room, TILE_MIN_WIDTH, PADDING + photoHeight + CAPTION_HEIGHT, TILE_GAP);
    int scale = minecraft.getWindow().getGuiScale();
    photos.sized(photoWidth * scale, photoHeight * scale);
    photos.look(minecraft);
    version = NONE;
  }

  /** Whether this player's new screenshots go to this album without asking; off until chosen. */
  private void addAutoSwitch(Minecraft minecraft, Toolbar toolbar, String board) {
    AlbumClient albums = live.albums();
    toolbar.add(
        screen.addButton(
            PaperButton.builder(
                    albums.auto(minecraft, board) ? AUTO_ON : AUTO_OFF,
                    button -> {
                      boolean auto = !albums.auto(minecraft, board);
                      albums.setAuto(minecraft, board, auto);
                      button.setMessage(auto ? AUTO_ON : AUTO_OFF);
                    })
                .tooltip(Tooltip.create(AUTO_HINT))
                .size(0, Toolbar.BUTTON_HEIGHT)
                .build()),
        AUTO_ON,
        AUTO_OFF);
  }

  @Override
  public int top() {
    return barBottom;
  }

  @Override
  public void refresh() {
    LiveUpdate.Entry entry = live.selectedEntry(LiveKind.PHOTOS);
    LiveContent content = entry == null ? null : live.shownContent(entry.board());
    if (version != photos.version() || content != album) {
      version = photos.version();
      album = content;
      list = entry == null ? own() : content == null ? List.of() : shared(entry.board(), content);
      captions = new FormattedCharSequence[list.size()];
      captionWidths = new int[list.size()];
    }
    Button folder = folderButton;
    if (folder != null) {
      folder.active = !list.isEmpty(); // Without any there may be no folder.
    }
    scroll = ScrollRange.clamp(scroll, grid.contentHeight(list.size()), areaBottom - barBottom);
  }

  private List<Picture> own() {
    return photos.list().stream().<Picture>map(Picture.Own::new).toList();
  }

  /** Newest first, like the player's own. */
  private static List<Picture> shared(String board, LiveContent album) {
    return album.photos().stream()
        .<Picture>map(photo -> new Picture.Shared(board, photo))
        .sorted(Comparator.comparing(Picture::taken).reversed())
        .toList();
  }

  /** Forgets the scroll offset (another album is shown). */
  void resetScroll() {
    scroll = 0;
  }

  @Override
  public @Nullable Component hint() {
    if (!list.isEmpty()) {
      return null;
    }
    if (live.selectedEntry(LiveKind.PHOTOS) != null) {
      return album == null
          ? LiveClient.text(LiveKind.PHOTOS, "notebook.live.loading")
          : Component.translatable(
              "notebook.album.none",
              Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage());
    }
    return photos.listed()
        ? Component.translatable(
            "notebook.photo.none",
            Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage())
        : LOADING;
  }

  @Override
  public void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    if (version != photos.version()) {
      screen.layOut(); // The folder has been listed.
    }
    Minecraft minecraft = Minecraft.getInstance();
    photos.nextFrame();
    int view = areaBottom - barBottom;
    int count = list.size();
    int hovered = photoAt(mouseX, mouseY);
    int end = grid.endVisible(scroll, view, count);
    graphics.enableScissor(areaLeft, barBottom, areaRight, areaBottom);
    for (int tile = grid.firstVisible(scroll); tile < end; tile++) {
      if (tile % grid.columns() == 0) {
        // Vanilla compares each element with all those of its stratum: see PlacesView.
        graphics.nextStratum();
      }
      int left = areaLeft + grid.tileLeft(tile);
      int top = barBottom + grid.tileTop(tile) - scroll;
      int right = left + grid.tileWidth();
      BookLook.slip(graphics, left, top, right, top + grid.tileHeight(), tile, tile == hovered);
      extractPhoto(minecraft, graphics, list.get(tile), left + PADDING, top + PADDING);
      FormattedCharSequence caption = caption(tile);
      graphics.text(
          font,
          caption,
          (left + right - captionWidths[tile]) / 2,
          top + PADDING + photoHeight + PADDING + 1,
          BookLook.fadedInk(),
          false);
    }
    graphics.disableScissor();
    int content = grid.contentHeight(count);
    if (content > view) {
      int barHeight = Math.max(MARGIN, view * view / content);
      int barY = barBottom + (view - barHeight) * scroll / (content - view);
      graphics.fill(
          areaRight - SCROLL_BAR_THICKNESS,
          barY,
          areaRight,
          barY + barHeight,
          BookLook.scrollBar());
    }
  }

  private void extractPhoto(
      Minecraft minecraft, GuiGraphicsExtractor graphics, Picture photo, int x, int y) {
    DynamicTexture texture = photos.copy(minecraft, photo);
    if (texture != null) {
      graphics.blit(
          texture.getTextureView(),
          texture.getSampler(),
          x,
          y,
          x + photoWidth,
          y + photoHeight,
          0,
          1,
          0,
          1);
      return;
    }
    graphics.fill(x, y, x + photoWidth, y + photoHeight, BookLook.listWash());
    if (photos.failed(photo)) {
      BookLook.centred(
          graphics,
          font,
          PhotoScreen.UNREADABLE,
          x + photoWidth / 2,
          y + (photoHeight - GLYPH_HEIGHT) / 2,
          BookLook.redInk());
    }
  }

  private FormattedCharSequence caption(int index) {
    FormattedCharSequence made = captions[index];
    if (made == null) {
      made = screen.fit(PhotoScreen.caption(list.get(index), FormatStyle.SHORT), photoWidth);
      captions[index] = made;
      captionWidths[index] = font.width(made);
    }
    return made;
  }

  /** The photo at a GUI point, or {@link #NONE}. */
  private int photoAt(double x, double y) {
    if (y < barBottom || y >= areaBottom) {
      return NONE;
    }
    return grid.indexAt((int) x - areaLeft, (int) y - barBottom + scroll, list.size());
  }

  @Override
  public boolean mouseClicked(double x, double y) {
    int index = photoAt(x, y);
    if (index == NONE) {
      return false;
    }
    screen.openChild(new PhotoScreen(screen, live, photos, list, index));
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double sideways, double upDown) {
    scroll =
        ScrollRange.clamp(
            scroll - (int) Math.round(upDown * SCROLL_STEP),
            grid.contentHeight(list.size()),
            areaBottom - barBottom);
    return true;
  }

  @Override
  public void extractDragged(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {}

  @Override
  public boolean dragging() {
    return false;
  }

  @Override
  public boolean mouseDragged(double x, double y) {
    return false;
  }

  @Override
  public boolean mouseReleased(double x, double y) {
    return false;
  }

  @Override
  public void cancelPress() {}

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hooks.

  /** The names of the files shown, in order. */
  List<String> names() {
    return list.stream().map(Picture::name).toList();
  }

  /** Whether every photo in view has its picture, or is known to be unreadable. */
  boolean allLoaded() {
    int end = grid.endVisible(scroll, areaBottom - barBottom, list.size());
    Minecraft minecraft = Minecraft.getInstance();
    for (int tile = grid.firstVisible(scroll); tile < end; tile++) {
      Picture photo = list.get(tile);
      if (photos.copy(minecraft, photo) == null && !photos.failed(photo)) {
        return false;
      }
    }
    return photos.listed();
  }

  /** What the tile of a photo says under it. */
  String captionText(int index) {
    return NotebookScreen.plain(caption(index));
  }

  /** GUI position of the shared album's Share button. */
  int[] shareButton() {
    Button share = Objects.requireNonNull(shareButton);
    return new int[] {share.getX() + share.getWidth() / 2, share.getY() + share.getHeight() / 2};
  }

  /** GUI position of the middle of a photo (the section scrolled to the top). */
  int[] centre(int index) {
    return new int[] {
      areaLeft + grid.tileLeft(index) + grid.tileWidth() / 2,
      barBottom + grid.tileTop(index) + photoHeight / 2
    };
  }
}
