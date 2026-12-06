package dev.velorium.fabric;

import dev.velorium.Velorium;
import net.fabricmc.api.ClientModInitializer;

public final class VeloriumFabric implements ClientModInitializer {
   public void onInitializeClient() {
      Velorium.initClient(new FabricPlatform());
      FabricKey.register();
   }
}
