package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Dye;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.core.StickyNote;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Edits one sticky note, or writes a new one: its text (several lines; Enter is a new line) and its
 * colour, then Save, Cancel and, for an existing note, Delete after a confirmation. Save is only
 * active with some text. The note keeps its place on the corkboard. What was typed survives the
 * delete confirmation and window resizes.
 */
public final class NoteEditScreen extends PaperScreen {
  private static final int MAX_WIDTH = 300;
  private static final int MARGIN = 8;
  private static final int FIELD_HEIGHT = 20;
  private static final int TITLE_Y = 8;
  private static final int TOP = 22;
  private static final int LABEL_GAP = 11;
  private static final int SECTION_GAP = 4;
  private static final int MIN_TEXT_HEIGHT = 30;

  private static final Component TEXT_LABEL = Component.translatable("notebook.note.text");
  private static final Component SAVE = Component.translatable("notebook.save");
  private static final Component DELETE = Component.translatable("notebook.note.delete");

  private final Screen back;
  private final boolean editable;
  private final StickyNote initial;
  private final Consumer<StickyNote> onSave;
  private final @Nullable Runnable onDelete;
  private final List<ColorSwatch> swatches = new ArrayList<>();
  private String noteText;
  private Dye noteColor;
  private @Nullable MultiLineEditBox textBox;
  private @Nullable Button saveButton;
  private @Nullable Button shareButton;
  private int left;

  /**
   * @param back the notebook, shown again after any button
   * @param initial the note edited, or a blank one where a new note goes
   * @param onSave receives the note as saved
   * @param onDelete deletes the edited note (null for a new one: no Delete button)
   * @param editable false to only show the note (a read-only notebook): the colour cannot change,
   *     the text takes no edits and there is only a Back button
   */
  NoteEditScreen(
      Screen back,
      StickyNote initial,
      Consumer<StickyNote> onSave,
      @Nullable Runnable onDelete,
      boolean editable) {
    super(
        Component.translatable(
            !editable
                ? "notebook.note.view.title"
                : onDelete == null ? "notebook.note.new.title" : "notebook.note.edit.title"));
    this.editable = editable;
    this.back = back;
    this.initial = initial;
    this.onSave = onSave;
    this.onDelete = onDelete;
    this.noteText = initial.text();
    this.noteColor = initial.color();
  }

  @Override
  protected void init() {
    int panel = ColorSwatch.stripWidth(Math.min(width - MARGIN * 2, MAX_WIDTH));
    left = (width - panel) / 2;
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    int swatch = ColorSwatch.stripHeight(panel, false);
    int swatchY = buttonsY - SECTION_GAP - swatch;
    int textTop = TOP + LABEL_GAP;
    int textHeight = Math.max(MIN_TEXT_HEIGHT, swatchY - SECTION_GAP - textTop);
    MultiLineEditBox text =
        MultiLineEditBox.builder()
            .setX(left)
            .setY(textTop)
            // Hides vanilla's "0/2000" counter, drawn under the box over the colour swatches; the
            // limit (setCharacterLimit) still applies (MultiLineEditBox#extractDecorations).
            .setShowDecorations(false)
            .setShowBackground(false)
            .setTextColor(BookLook.ink())
            .setTextShadow(false)
            .setCursorColor(BookLook.ink())
            .build(font, panel, textHeight, TEXT_LABEL);
    text.setCharacterLimit(NotebookLimits.MAX_NOTE_TEXT_LENGTH);
    text.setValue(noteText);
    text.setValueListener(this::typed);
    addRenderableOnly(BookLook.fieldBehind(text));
    textBox = addRenderableWidget(text);

    swatches.clear();
    for (ColorSwatch each : ColorSwatch.strip(left, swatchY, panel, null, this::chosen)) {
      swatches.add(addRenderableWidget(each));
    }
    choose(noteColor);

    // An existing note (or any note shown read-only) can be shared.
    boolean shareable = !editable || onDelete != null;
    List<Component> texts = new ArrayList<>();
    texts.add(editable ? SAVE : CommonComponents.GUI_BACK);
    if (editable) {
      texts.add(CommonComponents.GUI_CANCEL);
    }
    if (shareable) {
      texts.add(ShareScreen.label());
    }
    if (editable && onDelete != null) {
      texts.add(DELETE);
    }
    ButtonRow row = new ButtonRow(font, left, panel, texts.toArray(new Component[0]));
    if (!editable) {
      for (ColorSwatch each : swatches) {
        each.active = false;
      }
      addRenderableWidget(
          PaperButton.builder(CommonComponents.GUI_BACK, button -> onClose())
              .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
              .build());
      addShareButton(row.x(1), buttonsY, row.width(1));
      return;
    }
    saveButton =
        addRenderableWidget(
            PaperButton.builder(SAVE, button -> save())
                .bounds(row.x(0), buttonsY, row.width(0), FIELD_HEIGHT)
                .build());
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(row.x(1), buttonsY, row.width(1), FIELD_HEIGHT)
            .build());
    if (onDelete != null) {
      addShareButton(row.x(2), buttonsY, row.width(2));
      addRenderableWidget(
          PaperButton.builder(DELETE, button -> confirmDelete())
              .bounds(row.x(3), buttonsY, row.width(3), FIELD_HEIGHT)
              .build());
    }
    typed(noteText);
  }

  /** Shares the note as it is on screen (saved or not). */
  private void addShareButton(int x, int y, int buttonWidth) {
    shareButton =
        addRenderableWidget(
            ShareScreen.button(
                minecraft.gui::setScreen,
                () -> new ShareScreen(this, SharedContent.note(typedNote())),
                x,
                y,
                buttonWidth,
                FIELD_HEIGHT));
  }

  @Override
  protected void setInitialFocus() {
    MultiLineEditBox text = textBox;
    if (text != null) {
      setInitialFocus(text);
    }
  }

  private void typed(String typed) {
    noteText = typed;
    Button save = saveButton;
    if (save != null) {
      save.active = canSave();
    }
    Button share = shareButton;
    if (share != null) {
      share.active = ShareScreen.available() && hasText();
    }
  }

  private void chosen(@Nullable Dye dye) {
    if (dye != null) { // A note always has a colour: its strip has no "no colour".
      choose(dye);
    }
  }

  private void choose(Dye dye) {
    noteColor = dye;
    for (ColorSwatch swatch : swatches) {
      swatch.setChosen(swatch.dye() == dye);
    }
  }

  private boolean canSave() {
    return editable && hasText();
  }

  private boolean hasText() {
    return !NotebookLimits.noteText(noteText).isBlank();
  }

  /** The note as it is on screen, where it was on the corkboard. */
  private StickyNote typedNote() {
    return new StickyNote(noteText, noteColor, initial.x(), initial.y(), initial.pin());
  }

  private void save() {
    if (!canSave()) {
      return;
    }
    onSave.accept(typedNote());
    onClose();
  }

  private void confirmDelete() {
    Runnable delete = onDelete;
    if (delete == null) {
      return;
    }
    minecraft.gui.setScreen(
        new PaperConfirmScreen(
            confirmed -> {
              if (confirmed) {
                delete.run();
                onClose();
              } else {
                minecraft.gui.setScreen(this);
              }
            },
            Component.translatable("notebook.note.delete.title"),
            Component.translatable("notebook.note.delete.message")));
  }

  /** A read-only note lets through only the keys that move around or copy. */
  @Override
  public boolean keyPressed(KeyEvent event) {
    return !editable && !ReadOnlyInput.onlyReads(event) || super.keyPressed(event);
  }

  /** A read-only note takes no typed text. */
  @Override
  public boolean charTyped(CharacterEvent event) {
    return !editable || super.charTyped(event);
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
    graphics.text(font, TEXT_LABEL, left, TOP, BookLook.fadedInk(), BookLook.textShadow());
  }
}
