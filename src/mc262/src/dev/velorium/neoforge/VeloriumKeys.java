package dev.velorium.neoforge;

import dev.velorium.screen.SettingsKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

public final class VeloriumKeys {
   private VeloriumKeys() {
   }

   public static void register(IEventBus modBus) {
      modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
         event.registerCategory(SettingsKey.CATEGORY);
         event.register(SettingsKey.OPEN);
         event.register(SettingsKey.RELOAD);
         event.register(SettingsKey.TOGGLE);
         event.register(SettingsKey.HUD);
      });
   }
}
