package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.PlacesLayout;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The player's choices about the notebook, the same in every world ({@link SettingsStore}, which
 * writes each one as it is made): a button each, that switches between its two values.
 */
public final class SettingsScreen extends PaperScreen {
  static final Component CURSORS_SHOWN = Component.translatable("notebook.live.cursors.on");
  static final Component CURSORS_HIDDEN = Component.translatable("notebook.live.cursors.off");
  private static final Component LOOK_BOOK =
      option("notebook.settings.look", "notebook.settings.look.book");
  private static final Component LOOK_DARK_BOOK =
      option("notebook.settings.look", "notebook.settings.look.dark");
  private static final Component LOOK_PLAIN =
      option("notebook.settings.look", "notebook.settings.look.plain");
  private static final Component LAYOUT_GRID =
      option("notebook.settings.places_layout", "notebook.place.layout.grid");
  private static final Component LAYOUT_LIST =
      option("notebook.settings.places_layout", "notebook.place.layout.list");
  private static final Component FILTER_HERE =
      option("notebook.settings.places_dimension", "notebook.place.filter.here");
  private static final Component FILTER_ALL =
      option("notebook.settings.places_dimension", "notebook.place.filter.all");
  private static final Component PINS_CLEAR = Component.translatable("notebook.pin.clear.on");
  private static final Component PINS_SOLID = Component.translatable("notebook.pin.clear.off");
  private static final int BUTTON_HEIGHT = 20;
  private static final int ROW_STRIDE = 24;
  private static final int ROWS = 6;
  private static final int MIN_WIDTH = 200;
  private static final int TITLE_OFFSET = 20;
  private static final int DONE_OFFSET = 10;

  private final Screen back;
  private final SettingsStore settings;
  private int top;

  /** All as wide: as the longest text of any needs. */
  private int buttonWidth;

  SettingsScreen(Screen back, SettingsStore settings) {
    super(Component.translatable("notebook.settings.title"));
    this.back = back;
    this.settings = settings;
  }

  @Override
  protected void init() {
    top = (height - ROW_STRIDE * ROWS - DONE_OFFSET - BUTTON_HEIGHT) / 2 + TITLE_OFFSET / 2;
    int y = top;
    buttonWidth =
        Math.max(
            MIN_WIDTH,
            Toolbar.width(
                font,
                LOOK_BOOK,
                LOOK_DARK_BOOK,
                LOOK_PLAIN,
                CURSORS_SHOWN,
                CURSORS_HIDDEN,
                LAYOUT_GRID,
                LAYOUT_LIST,
                FILTER_HERE,
                FILTER_ALL,
                Pins.SHOWN,
                Pins.HIDDEN,
                PINS_CLEAR,
                PINS_SOLID));
    addRenderableWidget(
        PaperButton.builder(
                switch (settings.look()) {
                  case BOOK -> LOOK_BOOK;
                  case DARK_BOOK -> LOOK_DARK_BOOK;
                  case PLAIN -> LOOK_PLAIN;
                },
                button -> {
                  settings.setLook(settings.look().next());
                  rebuildWidgets();
                })
            .tooltip(Tooltip.create(Component.translatable("notebook.settings.look.hint")))
            .bounds((width - buttonWidth) / 2, y, buttonWidth, BUTTON_HEIGHT)
            .build());
    y += ROW_STRIDE;
    addSwitch(
        y,
        CURSORS_SHOWN,
        CURSORS_HIDDEN,
        "notebook.live.cursors.hint",
        settings::liveCursors,
        () -> settings.setLiveCursors(!settings.liveCursors()));
    y += ROW_STRIDE;
    addSwitch(
        y,
        LAYOUT_GRID,
        LAYOUT_LIST,
        "notebook.settings.places_layout.hint",
        () -> settings.placesLayout() == PlacesLayout.GRID,
        () ->
            settings.setPlacesLayout(
                settings.placesLayout() == PlacesLayout.GRID
                    ? PlacesLayout.LIST
                    : PlacesLayout.GRID));
    y += ROW_STRIDE;
    addSwitch(
        y,
        FILTER_HERE,
        FILTER_ALL,
        "notebook.place.filter.hint",
        settings::placesHereOnly,
        () -> settings.setPlacesHereOnly(!settings.placesHereOnly()));
    y += ROW_STRIDE;
    addSwitch(
        y,
        Pins.SHOWN,
        Pins.HIDDEN,
        "notebook.pin.hint",
        settings::pinsShown,
        () -> settings.setPinsShown(!settings.pinsShown()));
    y += ROW_STRIDE;
    addSwitch(
        y,
        PINS_CLEAR,
        PINS_SOLID,
        "notebook.pin.clear.hint",
        settings::pinsClear,
        () -> settings.setPinsClear(!settings.pinsClear()));
    y += ROW_STRIDE + DONE_OFFSET;
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_DONE, button -> onClose())
            .bounds((width - buttonWidth) / 2, y, buttonWidth, BUTTON_HEIGHT)
            .build());
  }

  private static Component option(String name, String value) {
    return CommonComponents.optionNameValue(
        Component.translatable(name), Component.translatable(value));
  }

  private void addSwitch(
      int y, Component on, Component off, String hint, BooleanSupplier value, Runnable flip) {
    addRenderableWidget(
        PaperButton.builder(
                value.getAsBoolean() ? on : off,
                button -> {
                  flip.run();
                  button.setMessage(value.getAsBoolean() ? on : off);
                })
            .tooltip(Tooltip.create(Component.translatable(hint)))
            .bounds((width - buttonWidth) / 2, y, buttonWidth, BUTTON_HEIGHT)
            .build());
  }

  /** The look's button rebuilds the buttons, itself among them: see {@link CardEditScreen}. */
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
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    BookLook.centred(graphics, font, title, width / 2, top - TITLE_OFFSET, BookLook.titleInk());
  }
}
