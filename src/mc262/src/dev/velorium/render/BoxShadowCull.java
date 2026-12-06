package dev.velorium.render;

import dev.velorium.Velorium;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;

public final class BoxShadowCull {
   private static final boolean PROPERTY = Boolean.getBoolean("velorium.boxShadowCull");
   private static final String ARM_FILE = "box-shadow-cull";
   private static Boolean armed;
   private static boolean announced;

   private BoxShadowCull() {
   }

   public static boolean asked() {
      boolean box = PROPERTY || file();
      announce(box);
      return box;
   }

   private static void announce(boolean box) {
      if (!announced) {
         announced = true;
         if (box) {
            Velorium.logger().warn("shadow-cull advanced=BOX file={} property=velorium.boxShadowCull", "box-shadow-cull");
         } else {
            Velorium.logger().info("shadow-cull advanced=SWEPT default");
         }
      }
   }

   private static boolean file() {
      if (armed != null) {
         return armed;
      } else {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.gameDirectory != null) {
            armed = Files.isRegularFile(minecraft.gameDirectory.toPath().resolve("velorium").resolve("box-shadow-cull"));
            return armed;
         } else {
            return false;
         }
      }
   }
}
