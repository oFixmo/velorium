package dev.velorium.screen;

import com.mojang.blaze3d.Blaze3D;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;

public final class Desktop {
   private Desktop() {
   }

   public static void openPath(Path path) {
      Blaze3D.openPath(path);
   }

   public static boolean fullscreen() {
      return (Boolean)Minecraft.getInstance().options.fullscreen().get();
   }
}
