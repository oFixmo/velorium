package dev.velorium.fabric;

import dev.velorium.platform.VeloriumPlatform;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

final class FabricPlatform implements VeloriumPlatform {
   @Override
   public String loaderName() {
      return "Fabric";
   }

   @Override
   public String loaderVersion() {
      return versionOf("fabricloader");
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
      return FabricLoader.getInstance().getGameDir();
   }

   @Override
   public boolean isModLoaded(String modId) {
      return FabricLoader.getInstance().isModLoaded(modId);
   }

   private static String versionOf(String modId) {
      return FabricLoader.getInstance().getModContainer(modId).map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
   }
}
