package dev.velorium.fabric;

import dev.velorium.platform.EngineStages;
import dev.velorium.screen.SettingsKey;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.EndTick;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.StartTick;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

final class FabricKey {
   private FabricKey() {
   }

   static void register() {
      KeyMappingHelper.registerKeyMapping(SettingsKey.OPEN);
      KeyMappingHelper.registerKeyMapping(SettingsKey.RELOAD);
      KeyMappingHelper.registerKeyMapping(SettingsKey.TOGGLE);
      KeyMappingHelper.registerKeyMapping(SettingsKey.HUD);
      ClientTickEvents.START_CLIENT_TICK.register((StartTick)var0 -> EngineStages.clientTickStart());
      ClientTickEvents.END_CLIENT_TICK.register((EndTick)var0 -> EngineStages.clientTick());
   }
}
