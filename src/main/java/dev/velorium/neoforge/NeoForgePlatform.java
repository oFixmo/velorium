package dev.velorium.neoforge;

import dev.velorium.platform.VeloriumPlatform;
import java.nio.file.Path;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

final class NeoForgePlatform implements VeloriumPlatform {
   @Override
   public String loaderName() {
      return "NeoForge";
   }

   @Override
   public String loaderVersion() {
      return versionOf("neoforge");
   }

   @Override
   public String modVersion() {
      return versionOf("velorium");
   }

   @Override
   public String minecraftVersion() {
      return versionOf("minecraft");
   }

   @Override
   public Path gameDirectory() {
      return FMLPaths.GAMEDIR.get();
   }

   @Override
   public boolean isModLoaded(String modId) {
      return ModList.get().isLoaded(modId);
   }

   private static String versionOf(String modId) {
      return ModList.get().getModContainerById(modId).map(container -> container.getModInfo().getVersion().toString()).orElse("unknown");
   }
}
