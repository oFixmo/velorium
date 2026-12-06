package dev.velorium.screen;

import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;

// 26.2 form: Blaze3D has no openPath here (that arrives on 26.3), so the
// platform opener is AWT's desktop where one exists, and the OS shell
// opener elsewhere.
public final class Desktop {
   private Desktop() {
   }

   public static void openPath(Path path) {
      if (!java.awt.GraphicsEnvironment.isHeadless()) {
         try {
            java.awt.Desktop.getDesktop().open(path.toFile());
            return;
         } catch (IOException | UnsupportedOperationException ignored) {
         }
      }

      String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
      String opener = os.contains("mac") ? "open" : os.contains("win") ? "explorer" : "xdg-open";

      try {
         new ProcessBuilder(opener, path.toAbsolutePath().toString()).start();
      } catch (IOException ignored) {
      }
   }

   public static boolean fullscreen() {
      return (Boolean)Minecraft.getInstance().options.fullscreen().get();
   }
}
