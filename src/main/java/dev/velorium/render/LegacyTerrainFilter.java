package dev.velorium.render;

import dev.velorium.Velorium;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LegacyTerrainFilter {
   private static final boolean PROPERTY = Boolean.getBoolean("velorium.legacyTerrainFilter");
   private static final String ARM_FILE = "legacy-terrain-filter";
   private static volatile boolean armed;
   private static volatile boolean announced;

   private LegacyTerrainFilter() {
   }

   public static boolean armed() {
      announce(armed);
      return armed;
   }

   public static void read(Path gameDirectory) {
      armed = PROPERTY || Files.isRegularFile(gameDirectory.resolve("velorium").resolve("legacy-terrain-filter"));
      announced = false;
   }

   private static void announce(boolean on) {
      if (!announced) {
         announced = true;
         if (on) {
            Velorium.logger()
               .warn(
                  "A pack's terrain reads the block atlas through the GAME's filtered sampler, asked for by velorium/{} or by -Dvelorium.legacyTerrainFilter. That is what this engine bound before and what Iris never binds. Remove it and reload the pack to go back",
                  "legacy-terrain-filter"
               );
         } else {
            Velorium.logger()
               .info(
                  "A pack's terrain reads the block atlas unfiltered, as it does under Iris. velorium/{} would put the game's filtered sampler back, and this line is said either way so that a reading can name the state it was taken under",
                  "legacy-terrain-filter"
               );
         }
      }
   }
}
