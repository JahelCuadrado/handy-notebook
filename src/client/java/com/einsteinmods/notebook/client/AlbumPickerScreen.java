package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.LiveUpdate;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Chooses which shared album a screenshot goes to: a button each, scrolled with the wheel. */
public final class AlbumPickerScreen extends PaperScreen {
  private static final int MAX_WIDTH = 220;
  private static final int MARGIN = 8;
  private static final int TITLE_Y = 8;
  private static final int LIST_TOP = 24;
  private static final int BUTTON_HEIGHT = 20;
  private static final int ROW_STRIDE = 22;

  private final Screen back;
  private final List<LiveUpdate.Entry> albums;
  private final Consumer<LiveUpdate.Entry> onPick;
  private int scroll;
  private int visible = 1;

  AlbumPickerScreen(Screen back, List<LiveUpdate.Entry> albums, Consumer<LiveUpdate.Entry> onPick) {
    super(Component.translatable("notebook.album.pick.title"));
    this.back = back;
    this.albums = albums;
    this.onPick = onPick;
  }

  @Override
  protected void init() {
    int panel = Math.min(width - MARGIN * 2, MAX_WIDTH);
    int left = (width - panel) / 2;
    int backY = height - MARGIN - BUTTON_HEIGHT;
    visible = Math.max(1, (backY - LIST_TOP) / ROW_STRIDE);
    scroll = Math.clamp(scroll, 0, Math.max(0, albums.size() - visible));
    for (int row = 0; row < Math.min(visible, albums.size()); row++) {
      LiveUpdate.Entry album = albums.get(scroll + row);
      Component name = Component.literal(Toolbar.cut(font, album.title(), panel - MARGIN * 2));
      addRenderableWidget(
          PaperButton.builder(
                  name,
                  button -> {
                    onPick.accept(album);
                    onClose();
                  })
              .bounds(left, LIST_TOP + row * ROW_STRIDE, panel, BUTTON_HEIGHT)
              .build());
    }
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(left, backY, panel, BUTTON_HEIGHT)
            .build());
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    int next =
        Math.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, albums.size() - visible));
    if (next != scroll) {
      scroll = next;
      rebuildWidgets();
    }
    return true;
  }

  @Override
  public void onClose() {
    minecraft.gui.setScreen(back);
  }

  @Override
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    BookLook.centred(graphics, font, title, width / 2, TITLE_Y, BookLook.titleInk());
  }
}
