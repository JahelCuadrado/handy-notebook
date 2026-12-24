package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.NotebookLimits;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Asks for one name (a new or renamed board or column), and for a board its icon too: a text box
 * (after the icon's button), Done and Cancel. Done is only active while the name is not blank;
 * Enter in the name box is Done, Escape or Cancel go back without a change.
 */
public final class TextPromptScreen extends PaperScreen {
  private static final int FIELD_WIDTH = 200;
  private static final int FIELD_HEIGHT = 20;
  private static final int GAP = 4;
  private static final Component ICON = Component.translatable("notebook.card.icon");
  private static final ItemStack ICON_PLACEHOLDER = new ItemStack(Items.ITEM_FRAME);
  private static final int TITLE_OFFSET = 30;
  private static final int BUTTONS_OFFSET = 28;

  private final Screen back;
  private final BiFunction<String, String, Screen> onDone;
  private final boolean withIcon;
  private String value;
  private String icon;
  private @Nullable EditBox nameBox;
  private @Nullable Button doneButton;

  /**
   * @param back the screen to return to (the notebook)
   * @param onDone receives the cleaned name, then the notebook is shown again
   */
  TextPromptScreen(Screen back, Component title, String initial, Consumer<String> onDone) {
    this(
        back,
        title,
        initial,
        "",
        false,
        (name, noIcon) -> {
          onDone.accept(name);
          return back;
        });
  }

  private TextPromptScreen(
      Screen back,
      Component title,
      String initial,
      String icon,
      boolean withIcon,
      BiFunction<String, String, Screen> onDone) {
    super(title);
    this.back = back;
    this.onDone = onDone;
    this.withIcon = withIcon;
    this.value = initial;
    this.icon = icon;
  }

  /**
   * Asks for a name and an icon.
   *
   * @param icon the icon now (an item id, empty for none)
   * @param onDone receives the cleaned name and the icon
   */
  static TextPromptScreen withIcon(
      Screen back,
      Component title,
      String initial,
      String icon,
      BiConsumer<String, String> onDone) {
    return new TextPromptScreen(
        back,
        title,
        initial,
        icon,
        true,
        (name, chosen) -> {
          onDone.accept(name, chosen);
          return back;
        });
  }

  /**
   * Asks for the name and icon of something new, then for the rest.
   *
   * @param next makes the screen shown after this one, with the cleaned name and the icon
   */
  static TextPromptScreen withIconThen(
      Screen back, Component title, BiFunction<String, String, Screen> next) {
    return new TextPromptScreen(back, title, "", "", true, next);
  }

  @Override
  protected void init() {
    int left = (width - FIELD_WIDTH) / 2;
    int fieldY = height / 2 - FIELD_HEIGHT / 2;
    int boxLeft = left;
    if (withIcon) {
      boxLeft += ItemIconButton.SIZE + GAP;
      addRenderableWidget(
          new ItemIconButton(
              left, fieldY, Looks.icon(icon), ICON_PLACEHOLDER, ICON, button -> pickIcon()));
    }
    EditBox name =
        new PaperField(
            font, boxLeft, fieldY, left + FIELD_WIDTH - boxLeft, FIELD_HEIGHT, getTitle());
    name.setMaxLength(NotebookLimits.MAX_TITLE_LENGTH);
    name.setValue(value);
    name.setResponder(this::typed);
    nameBox = addRenderableWidget(name);
    ButtonRow row =
        new ButtonRow(
            font, left, FIELD_WIDTH, CommonComponents.GUI_DONE, CommonComponents.GUI_CANCEL);
    int buttonsY = fieldY + BUTTONS_OFFSET;
    doneButton =
        addRenderableWidget(
            PaperButton.builder(CommonComponents.GUI_DONE, button -> done())
                .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
                .build());
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(1), buttonsY, row.width(1), FIELD_HEIGHT)
            .build());
    typed(value);
  }

  @Override
  protected void setInitialFocus() {
    EditBox name = nameBox;
    if (name != null) {
      setInitialFocus(name);
    }
  }

  private void pickIcon() {
    minecraft.gui.setScreen(new ItemPickerScreen(this, id -> icon = id));
  }

  private void typed(String text) {
    value = text;
    Button done = doneButton;
    if (done != null) {
      done.active = !NotebookLimits.title(text).isEmpty();
    }
  }

  private void done() {
    String name = NotebookLimits.title(value);
    if (name.isEmpty()) {
      return;
    }
    minecraft.gui.setScreen(onDone.apply(name, icon));
  }

  /** Enter is Done only from the name box; on a button it presses that button. */
  @Override
  public boolean keyPressed(KeyEvent event) {
    EditBox name = nameBox;
    if (event.isConfirmation() && name != null && getFocused() == name) {
      done();
      return true;
    }
    return super.keyPressed(event);
  }

  @Override
  public void onClose() {
    minecraft.gui.setScreen(back);
  }

  @Override
  public void extractRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    BookLook.centred(
        graphics,
        font,
        title,
        width / 2,
        height / 2 - FIELD_HEIGHT / 2 - TITLE_OFFSET,
        BookLook.titleInk());
  }
}
