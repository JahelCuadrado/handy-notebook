package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.BoardChange;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The buttons over a shared list of places or album that are about it and not about what it holds:
 * its people (for its owner), its name and icon (for who may edit) and leaving it (for guests).
 */
final class LiveActions {
  private LiveActions() {}

  /** Adds the ones this player has; returns the first, Share, or null for a guest. */
  static @Nullable Button add(
      Toolbar toolbar, NotebookScreen screen, LiveClient live, LiveUpdate.Entry entry) {
    Button share = null;
    if (entry.role() == LiveRole.OWNER) {
      share =
          button(
              toolbar,
              screen,
              "notebook.share",
              () -> screen.openChild(new LiveMembersScreen(screen, live, entry)));
    }
    if (entry.role().canEdit()) {
      button(toolbar, screen, "notebook.board.edit", () -> edit(screen, live, entry));
    }
    if (entry.role() != LiveRole.OWNER) {
      button(toolbar, screen, "notebook.live.leave", () -> leave(screen, live, entry));
    }
    return share;
  }

  static Button button(Toolbar toolbar, NotebookScreen screen, String key, Runnable action) {
    return toolbar.add(
        screen.addButton(
            PaperButton.builder(Component.translatable(key), pressed -> action.run())
                .size(0, Toolbar.BUTTON_HEIGHT)
                .build()));
  }

  private static void edit(NotebookScreen screen, LiveClient live, LiveUpdate.Entry entry) {
    screen.openChild(
        TextPromptScreen.withIcon(
            screen,
            Component.translatable(
                entry.kind() == LiveKind.PHOTOS
                    ? "notebook.album.edit.title"
                    : "notebook.place.list.edit.title"),
            entry.title(),
            entry.icon(),
            (name, icon) -> {
              // What was not touched stays as it is now: someone else may have changed it.
              LiveContent now = live.shownContent(entry.board());
              String latestName = now == null ? entry.title() : now.title();
              String latestIcon = now == null ? entry.icon() : now.icon();
              live.change(
                  entry.board(),
                  new BoardChange.RenameBoard(
                      name.equals(entry.title()) ? latestName : name,
                      icon.equals(entry.icon()) ? latestIcon : icon));
            }));
  }

  /** Changes only its icon: its name stays as it is now. */
  static void setIcon(LiveClient live, LiveUpdate.Entry entry, String icon) {
    LiveContent now = live.shownContent(entry.board());
    live.change(
        entry.board(),
        new BoardChange.RenameBoard(now == null ? entry.title() : now.title(), icon));
  }

  private static void leave(NotebookScreen screen, LiveClient live, LiveUpdate.Entry entry) {
    screen.confirm(
        LiveClient.text(entry.kind(), "notebook.live.leave.title"),
        LiveClient.text(entry.kind(), "notebook.live.leave.message", entry.title(), entry.owner()),
        () -> live.leave(entry.board()));
  }
}
