package com.einsteinmods.notebook.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * What the notebook shows right of its sidebar for one {@link Section}. The {@link NotebookScreen}
 * owns the sidebar, the dialogs and saving, and forwards everything else here: layout ({@link
 * #init}, {@link #refresh}), drawing and the mouse. Coordinates are GUI pixels.
 *
 * <p>Contract: {@link #refresh} does the work (wrapping, layout) whenever the notebook changes;
 * {@link #extract} and {@link #extractDragged} run every frame and must not allocate.
 */
interface SectionView {
  /**
   * Lays out the area from {@code left} to {@code right}, top to {@code bottom} of the screen, and
   * adds this section's buttons to the screen. {@link #refresh} follows.
   */
  void init(int left, int right, int bottom);

  /** Rebuilds what is drawn from the store's notebook. Never per frame. */
  void refresh();

  /** The bottom of the bar with this section's buttons, set by {@link #init}: one row or more. */
  int top();

  /** A centred line for an empty or unavailable section, or null. */
  @Nullable Component hint();

  void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

  /** Draws the item being dragged, above everything (only while {@link #dragging}). */
  void extractDragged(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

  /** True while the player drags something (hover effects are then off). */
  boolean dragging();

  /** A left click in this section's area (right of the sidebar). */
  boolean mouseClicked(double x, double y);

  /** Left-button drag; false when no press of this section is in progress. */
  boolean mouseDragged(double x, double y);

  /** Left-button release at a GUI point; false when no press of this section is in progress. */
  boolean mouseReleased(double x, double y);

  /**
   * A scroll at a GUI point, already split into its sideways and up-down parts ({@link
   * com.einsteinmods.notebook.core.ScrollRange#horizontal}): a diagonal trackpad swipe has both.
   */
  boolean mouseScrolled(double x, double y, double sideways, double upDown);

  /** Drops a press or drag in progress, changing nothing. */
  void cancelPress();
}
