package dev.velorium.render;

import dev.velorium.Velorium;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ShaderDebugInfo {
   private static final boolean ASKED = Boolean.getBoolean("velorium.shaderDebugInfo");
   private static final AtomicBoolean ANNOUNCED = new AtomicBoolean();

   private ShaderDebugInfo() {
   }

   public static boolean asked() {
      return ASKED;
   }

   public static String cacheWord() {
      return ASKED ? "debug-info" : "no-debug-info";
   }

   public static void announce() {
      if (ANNOUNCED.compareAndSet(false, true)) {
         if (ASKED) {
            Velorium.logger()
               .warn(
                  "Modules compiled WITH debug info, asked for by velorium.shaderDebugInfo: two to three times the bytes, and a place a validation layer can name inside a shader"
               );
         } else {
            Velorium.logger().info("Modules compiled without debug info, property=velorium.shaderDebugInfo");
         }
      }
   }
}
