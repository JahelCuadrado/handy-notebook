package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.LiveContent;
import com.einsteinmods.notebook.core.LiveKind;
import com.einsteinmods.notebook.core.LiveRole;
import com.einsteinmods.notebook.core.LiveUpdate;
import com.einsteinmods.notebook.core.SharedContent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Who is on a live board, for its owner: every member and invited player with what they may do
 * (switched with a click) and Remove, then the other players online with Invite; below, Stop
 * sharing (after a confirmation), Send a copy and Back. The list is the server's: it is asked for
 * when the screen opens and drawn again whenever the server says it changed.
 *
 * <p>Cost: rows are widgets and texts remade on those changes, resize and scroll; a frame draws
 * them.
 */
public final class LiveMembersScreen extends PaperScreen {
  private static final int MAX_WIDTH = 300;
  private static final int MARGIN = 8;
  private static final int TITLE_Y = 8;
  private static final int LIST_TOP = 24;
  private static final int ROW_HEIGHT = 20;
  private static final int FIELD_HEIGHT = 20;
  private static final int BUTTON_GAP = 4;
  private static final int ACTION_HEIGHT = 18;
  private static final int LINE_HEIGHT = 10;

  private static final Component STOP = Component.translatable("notebook.live.stop");
  private static final Component SEND_COPY = Component.translatable("notebook.live.send_copy");
  private static final Component INVITE = Component.translatable("notebook.live.invite");
  private static final Component REMOVE = Component.translatable("notebook.live.remove");
  private static final Component CANCEL = Component.translatable("notebook.live.cancel_invitation");
  private static final Component NOBODY = Component.translatable("notebook.share.no_players");

  private enum Status {
    MEMBER,
    INVITED,
    OTHER
  }

  private record Row(UUID player, String name, LiveRole role, Status status) {}

  private final Screen back;
  private final LiveClient live;
  private final LiveUpdate.Entry entry;

  /** Players not invited yet whose invitation will let them edit. */
  private final Set<UUID> mayEdit = new HashSet<>();

  private List<Row> rows = List.of();
  private final List<FormattedCharSequence> names = new ArrayList<>();
  private int scroll;
  private boolean asked;

  // Layout, set by init().
  private int left;
  private int visible;

  LiveMembersScreen(Screen back, LiveClient live, LiveUpdate.Entry entry) {
    super(LiveClient.text(entry.kind(), "notebook.live.members.title", entry.title()));
    this.back = back;
    this.live = live;
    this.entry = entry;
  }

  @Override
  protected void init() {
    if (!asked) {
      asked = true;
      live.askMembers(entry.board());
    }
    rows = rows();
    int panel = Math.min(width - MARGIN * 2, MAX_WIDTH);
    left = (width - panel) / 2;
    int buttonsY = height - MARGIN - FIELD_HEIGHT;
    visible = Math.max(1, (buttonsY - BUTTON_GAP - LIST_TOP) / ROW_HEIGHT);
    scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible));
    names.clear();
    int actionWidth =
        Toolbar.width(
            font,
            Arrays.stream(Status.values())
                .map(LiveMembersScreen::action)
                .toArray(Component[]::new));
    int roleWidth = ShareScreen.roleWidth(font);
    int actionX = left + panel - actionWidth;
    int roleX = actionX - BUTTON_GAP - roleWidth;
    for (int index = scroll; index < rows.size() && index - scroll < visible; index++) {
      Row row = rows.get(index);
      int y = LIST_TOP + (index - scroll) * ROW_HEIGHT;
      Component name =
          row.status() == Status.INVITED
              ? Component.translatable("notebook.live.status.invited", row.name())
              : Component.literal(row.name());
      names.add(NotebookScreen.fit(font, name.getString(), roleX - BUTTON_GAP - left));
      addRenderableWidget(
          ShareScreen.roleButton(
              row.role().canEdit(), edit -> setRole(row, edit), roleX, y, roleWidth));
      addRenderableWidget(
          PaperButton.builder(action(row.status()), button -> act(row))
              .bounds(actionX, y, actionWidth, ACTION_HEIGHT)
              .build());
    }
    // A list has no copy to send: its places can be sent one by one from their editor.
    boolean copies = entry.kind() == LiveKind.BOARD;
    ButtonRow buttons =
        copies
            ? new ButtonRow(font, left, panel, STOP, SEND_COPY, CommonComponents.GUI_BACK)
            : new ButtonRow(font, left, panel, STOP, CommonComponents.GUI_BACK);
    int last = copies ? 2 : 1;
    addRenderableWidget(
        PaperButton.builder(STOP, button -> confirmStop())
            .bounds(buttons.x(0), buttonsY, buttons.width(0), FIELD_HEIGHT)
            .build());
    if (copies) {
      Button copy =
          addRenderableWidget(
              PaperButton.builder(SEND_COPY, button -> sendCopy())
                  .bounds(buttons.x(1), buttonsY, buttons.width(1), FIELD_HEIGHT)
                  .build());
      copy.active = live.shownContent(entry.board()) != null;
    }
    addRenderableWidget(
        PaperButton.builder(CommonComponents.GUI_BACK, button -> onClose())
            .bounds(buttons.x(last), buttonsY, buttons.width(last), FIELD_HEIGHT)
            .build());
  }

  /** Who is on the board, then the other players online. */
  private List<Row> rows() {
    List<Row> list = new ArrayList<>();
    Set<UUID> known = new HashSet<>();
    for (LiveUpdate.Member member : live.members(entry.board())) {
      known.add(member.player());
      list.add(
          new Row(
              member.player(),
              member.name(),
              member.role(),
              member.invited() ? Status.INVITED : Status.MEMBER));
    }
    for (PlayerInfo info : ShareScreen.otherPlayers(minecraft)) {
      UUID id = info.getProfile().id();
      if (known.add(id)) {
        LiveRole role = mayEdit.contains(id) ? LiveRole.EDIT : LiveRole.VIEW;
        list.add(new Row(id, info.getProfile().name(), role, Status.OTHER));
      }
    }
    return list;
  }

  private static Component action(Status status) {
    return switch (status) {
      case MEMBER -> REMOVE;
      case INVITED -> CANCEL;
      case OTHER -> INVITE;
    };
  }

  private void setRole(Row row, boolean edit) {
    if (row.status() != Status.OTHER) {
      live.setGuest(entry.board(), row.player(), edit ? LiveRole.EDIT : LiveRole.VIEW);
    } else if (edit) {
      mayEdit.add(row.player());
    } else {
      mayEdit.remove(row.player());
    }
  }

  private void act(Row row) {
    if (row.status() == Status.OTHER) {
      LiveRole role = mayEdit.contains(row.player()) ? LiveRole.EDIT : LiveRole.VIEW;
      live.setGuest(entry.board(), row.player(), role);
    } else {
      live.remove(entry.board(), row.player());
    }
  }

  private void confirmStop() {
    minecraft.gui.setScreen(
        new PaperConfirmScreen(
            confirmed -> {
              if (confirmed) {
                live.stopSharing(minecraft, entry.board());
              }
              minecraft.gui.setScreen(confirmed ? back : this);
            },
            LiveClient.text(entry.kind(), "notebook.live.stop.title"),
            LiveClient.text(entry.kind(), "notebook.live.stop.message", entry.title())));
  }

  private void sendCopy() {
    LiveContent content = live.shownContent(entry.board());
    if (content != null) {
      Board board = content.board();
      minecraft.gui.setScreen(new ShareScreen(this, SharedContent.board(board, content.places())));
    }
  }

  /** The server said who is on the board, or the board left this player's list. */
  void liveChanged() {
    for (LiveUpdate.Entry each : live.entries()) {
      if (each.board().equals(entry.board())) {
        rebuildWidgets();
        return;
      }
    }
    onClose();
  }

  @Override
  public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
    int next =
        Math.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, rows.size() - visible));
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
    if (rows.isEmpty()) {
      BookLook.centred(
          graphics, font, NOBODY, width / 2, LIST_TOP + LINE_HEIGHT, BookLook.fadedInk());
    }
    for (int index = 0; index < names.size(); index++) {
      boolean member = rows.get(scroll + index).status() == Status.MEMBER;
      graphics.text(
          font,
          names.get(index),
          left,
          LIST_TOP + index * ROW_HEIGHT + (ACTION_HEIGHT - font.lineHeight) / 2 + 1,
          member ? BookLook.ink() : BookLook.fadedInk(),
          BookLook.textShadow());
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Client GameTest hook.

  /** The names listed, as shown. */
  public List<String> shownNames() {
    return names.stream().map(NotebookScreen::plain).toList();
  }
}
