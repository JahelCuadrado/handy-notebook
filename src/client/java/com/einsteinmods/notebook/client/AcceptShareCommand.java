package com.einsteinmods.notebook.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/**
 * The client commands {@code /handynotebook accept <number>}, run by the "Add to my notebook"
 * button of a received share's chat line, and {@code /handynotebook join <number>}, run by a live
 * board's invitation, and {@code /handynotebook photo <number>}, run by the chat line that offers a
 * screenshot to the shared albums; {@code view} and {@code place} are its other buttons ({@link
 * ScreenshotLine}). Fabric runs client commands before vanilla sends a command (its {@code
 * ClientPacketListenerMixin} on {@code ClientPacketListener#sendCommand} and {@code
 * #sendUnattendedCommand}, the path of a chat click: {@code Screen#clickCommandAction}), so it
 * never reaches the server, with or without Notebook there. It needs no permission, so a click runs
 * it without a confirmation screen.
 */
final class AcceptShareCommand {
  private static final String ROOT = "handynotebook";
  private static final String ACCEPT = "accept";
  private static final String JOIN = "join";
  private static final String PHOTO = "photo";
  private static final String VIEW = "view";
  private static final String PLACE = "place";
  private static final String NUMBER = "number";
  private static final int FIRST_NUMBER = 1;

  private AcceptShareCommand() {}

  /** {@code ClientCommandRegistrationCallback}. */
  static void register(
      CommandDispatcher<FabricClientCommandSource> dispatcher,
      IncomingShares shares,
      LiveClient live,
      ScreenshotLine screenshots) {
    dispatcher.register(
        ClientCommands.literal(ROOT)
            .then(
                ClientCommands.literal(ACCEPT)
                    .then(
                        ClientCommands.argument(NUMBER, IntegerArgumentType.integer(FIRST_NUMBER))
                            .executes(
                                context -> {
                                  FabricClientCommandSource source = context.getSource();
                                  IncomingShares.Result result =
                                      shares.accept(
                                          source.getClient(),
                                          IntegerArgumentType.getInteger(context, NUMBER),
                                          source::sendFeedback);
                                  return result == IncomingShares.Result.ADDED ? 1 : 0;
                                })))
            .then(
                ClientCommands.literal(JOIN)
                    .then(
                        ClientCommands.argument(NUMBER, IntegerArgumentType.integer(FIRST_NUMBER))
                            .executes(
                                context ->
                                    live.join(
                                            IntegerArgumentType.getInteger(context, NUMBER),
                                            context.getSource()::sendFeedback)
                                        ? 1
                                        : 0)))
            .then(
                ClientCommands.literal(PHOTO)
                    .then(
                        ClientCommands.argument(NUMBER, IntegerArgumentType.integer(FIRST_NUMBER))
                            .executes(
                                context ->
                                    live.albums()
                                            .addOffered(
                                                context.getSource().getClient(),
                                                IntegerArgumentType.getInteger(context, NUMBER),
                                                context.getSource()::sendFeedback)
                                        ? 1
                                        : 0)))
            .then(
                ClientCommands.literal(VIEW)
                    .then(
                        ClientCommands.argument(NUMBER, IntegerArgumentType.integer(FIRST_NUMBER))
                            .executes(
                                context ->
                                    screenshots.view(
                                            context.getSource().getClient(),
                                            IntegerArgumentType.getInteger(context, NUMBER),
                                            context.getSource()::sendFeedback)
                                        ? 1
                                        : 0)))
            .then(
                ClientCommands.literal(PLACE)
                    .then(
                        ClientCommands.argument(NUMBER, IntegerArgumentType.integer(FIRST_NUMBER))
                            .executes(
                                context ->
                                    screenshots.savePlace(
                                            context.getSource().getClient(),
                                            IntegerArgumentType.getInteger(context, NUMBER),
                                            context.getSource()::sendFeedback)
                                        ? 1
                                        : 0))));
  }
}
