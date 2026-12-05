package dev.velorium.platform;

import java.nio.file.Path;

public interface VeloriumPlatform {
   String loaderName();

   String loaderVersion();

   String modVersion();

   String minecraftVersion();

   Path gameDirectory();

   boolean isModLoaded(String var1);
}
