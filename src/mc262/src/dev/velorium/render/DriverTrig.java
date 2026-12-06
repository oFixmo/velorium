package dev.velorium.render;

import dev.velorium.Velorium;
import dev.velorium.glsl.GlslTranslator;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DriverTrig {
   private static final boolean PROPERTY = Boolean.getBoolean("velorium.driverTrig");
   private static final String ARM_FILE = "driver-trig";
   private static boolean armed;

   private DriverTrig() {
   }

   public static void read(Path gameDirectory) {
      armed = PROPERTY || Files.isRegularFile(gameDirectory.resolve("velorium").resolve("driver-trig"));
      GlslTranslator.reduceTrig(!armed);
   }

   public static void announce() {
      int sites = GlslTranslator.trigSites();
      if (armed) {
         Velorium.logger()
            .warn(
               "Every sin and cos of this pack is left to the DRIVER, asked for by velorium/{} or by -Dvelorium.driverTrig, over {} call sites. A large argument sheds its low bits there, which is what the engine's own reduction was written against; remove it to go back",
               "driver-trig",
               sites
            );
      } else {
         Velorium.logger()
            .info(
               "Every sin and cos of this pack goes through the engine's own reduced-argument helper, over {} call sites, which is the default. velorium/{} would leave the driver's own two in place, and this line is said either way so that a reading can name the state it was taken under",
               sites,
               "driver-trig"
            );
      }
   }
}
