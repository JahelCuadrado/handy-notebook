package com.einsteinmods.notebook;

import com.einsteinmods.notebook.network.NotebookNetworking;
import net.fabricmc.api.ModInitializer;

/**
 * Common entrypoint (client and server): the share payloads and, on a server, the relay that passes
 * shares between players. Without Notebook on the server, clients still work alone; only sharing is
 * off.
 */
public final class NotebookMod implements ModInitializer {
  @Override
  public void onInitialize() {
    NotebookNetworking.register();
  }
}
