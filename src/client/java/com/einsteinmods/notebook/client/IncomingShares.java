package com.einsteinmods.notebook.client;

import com.einsteinmods.notebook.core.Board;
import com.einsteinmods.notebook.core.Notebook;
import com.einsteinmods.notebook.core.NotebookLimits;
import com.einsteinmods.notebook.core.PendingShares;
import com.einsteinmods.notebook.core.SharedContent;
import com.einsteinmods.notebook.network.ReceivedNotesPayload;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * Shares other players sent to this one ({@link ReceivedNotesPayload}), kept in memory only ({@link
 * PendingShares}) until the player presses "Add to my notebook" in the chat line, which runs the
 * client command {@code /handynotebook accept <number>} ({@link AcceptShareCommand}). Nothing
 * reaches the notebook before that, and joining a world or server forgets every share from before.
 *
 * <p>Cost: nothing per tick or frame; per share received, one read of at most 64 KB and one chat
 * line; per share accepted, one notebook change and one save. Client thread only.
 */
final class IncomingShares {
  private static final String COMMAND = "/handynotebook accept ";
  private static final String KIND_KEY = "notebook.share.kind.";
  private static final Component RECEIVED_COLUMN =
      Component.translatable("notebook.column.received");

  /** What {@link #accept} did, for the command's reply. */
  enum Result {
    ADDED,
    UNKNOWN,
    ALREADY_ADDED,
    READ_ONLY,
    FULL
  }

  private final NotebookStore store;
  private final PendingShares pending = new PendingShares();

  IncomingShares(NotebookStore store) {
    this.store = store;
  }

  /**
   * A share arrived: read it again (the server is not trusted either), keep it and tell the player
   * in the chat. Content that does not read, or from a player this one hides or blocks (Social
   * Interactions), is dropped without a word.
   */
  void received(Minecraft minecraft, ReceivedNotesPayload payload) {
    if (minecraft.isBlocked(payload.senderId())) {
      return;
    }
    Optional<SharedContent> content = SharedContent.decode(payload.kind(), payload.content());
    if (content.isEmpty()) {
      return;
    }
    // Cleaned like a title: no formatting codes, no line breaks, short.
    String sender = NotebookLimits.title(payload.sender());
    int number = pending.add(sender, content.get());
    minecraft.gui.hud.getChat().addClientSystemMessage(chatLine(sender, content.get(), number));
  }

  /** "Alex shared the card "Iron farm" with you [Add to my notebook]". */
  static Component chatLine(String sender, SharedContent content, int number) {
    MutableComponent button =
        Component.translatable("notebook.share.accept")
            .withStyle(
                style ->
                    style
                        .withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent.RunCommand(COMMAND + number))
                        .withHoverEvent(
                            new HoverEvent.ShowText(
                                Component.translatable("notebook.share.accept.hover"))));
    return Component.translatable(
        "notebook.share.received",
        Component.literal(sender),
        Component.translatable(KIND_KEY + content.kind().name().toLowerCase(Locale.ROOT)),
        Component.literal(content.title()),
        button);
  }

  /**
   * Adds share {@code number} to the notebook of the world or server the player is in and saves it;
   * see {@link SharedContent#addTo} for where each kind goes.
   *
   * @param message receives the reply to show
   */
  Result accept(Minecraft minecraft, int number, Consumer<Component> message) {
    PendingShares.Pending share = pending.get(number);
    if (share == null) {
      message.accept(Component.translatable("notebook.share.unknown", PendingShares.MAX_PENDING));
      return Result.UNKNOWN;
    }
    if (share.accepted()) {
      message.accept(Component.translatable("notebook.share.already_added"));
      return Result.ALREADY_ADDED;
    }
    store.open(minecraft);
    if (!store.editable()) {
      message.accept(Component.translatable("notebook.share.read_only"));
      return Result.READ_ONLY;
    }
    Notebook notebook = store.notebook();
    int board =
        notebook.boards().isEmpty()
            ? 0
            : Math.clamp(store.selectedBoard(), 0, notebook.boards().size() - 1);
    String received = RECEIVED_COLUMN.getString();
    Optional<Notebook> next =
        share.content().addTo(notebook, board, store.selectedNoteBoard(), received);
    if (next.isEmpty()) {
      message.accept(Component.translatable("notebook.share.full"));
      return Result.FULL;
    }
    store.update(next.get());
    store.saveIfDirty(minecraft);
    pending.markAccepted(number);
    message.accept(
        addedMessage(share.content(), next.get(), board, received, store.selectedNoteBoard()));
    return Result.ADDED;
  }

  private static Component addedMessage(
      SharedContent content, Notebook next, int board, String received, int noteBoard) {
    return switch (content.kind()) {
      case CARD ->
          Component.translatable(
              "notebook.share.added.card", received, next.boards().get(board).title());
      case COLUMN -> {
        Board target = next.boards().get(board);
        yield Component.translatable(
            "notebook.share.added.column", target.columns().getLast().title(), target.title());
      }
      case BOARD ->
          Component.translatable("notebook.share.added.board", next.boards().getLast().title());
      case NOTE ->
          Component.translatable(
              "notebook.share.added.note", NotesView.name(next.noteBoards().get(noteBoard)));
      case NOTE_BOARD ->
          Component.translatable(
              "notebook.share.added.note_board", NotesView.name(next.noteBoards().getLast()));
      case PLACE -> Component.translatable("notebook.share.added.place");
    };
  }

  /**
   * {@code ClientPlayConnectionEvents.JOIN}: what was not accepted before is forgotten. Not on
   * DISCONNECT, which Fabric fires on the network thread, and not at all when the connection drops
   * while the server is reconfiguring it.
   */
  void joined() {
    pending.clear();
  }
}
