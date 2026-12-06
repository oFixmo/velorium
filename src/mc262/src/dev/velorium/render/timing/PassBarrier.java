package dev.velorium.render.timing;

import dev.velorium.Velorium;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;

public final class PassBarrier {
   private static final boolean PROPERTY = Boolean.getBoolean("velorium.fullPassBarrier");
   private static final String ARM_FILE = "full-pass-barrier";
   private static Boolean armed;
   private static boolean announced;

   private PassBarrier() {
   }

   public static boolean full() {
      if (PROPERTY) {
         announce();
         return true;
      } else {
         if (armed == null) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.gameDirectory == null) {
               return false;
            }

            armed = Files.isRegularFile(minecraft.gameDirectory.toPath().resolve("velorium").resolve("full-pass-barrier"));
         }

         if (armed) {
            announce();
         }

         return armed;
      }
   }

   private static void announce() {
      if (!announced) {
         announced = true;
         Velorium.logger()
            .warn(
               "Every render pass closes on the game's full memory barrier, asked for by velorium/{} or by -Dvelorium.fullPassBarrier. The image is the safe one and the frame is slower; remove it to go back to the narrow wait",
               "full-pass-barrier"
            );
      }
   }
}
