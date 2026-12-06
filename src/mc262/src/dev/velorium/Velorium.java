package dev.velorium;

import dev.velorium.platform.VeloriumPlatform;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Velorium {
   public static final String MOD_ID = "velorium";
   public static final String MOD_NAME = "Velorium";
   private static final Logger LOGGER = LoggerFactory.getLogger("Velorium");
   private static final String BUILD_STAMP = "/velorium-build-identity";
   private static final String BUILD_IDENTITY = readBuildIdentity();
   private static VeloriumPlatform platform;

   private Velorium() {
   }

   public static Logger logger() {
      return LOGGER;
   }

   public static String cacheVersion() {
      String version = platform().modVersion();
      int dash = version.indexOf(45);
      if (dash < 0) {
         return version;
      } else {
         int dot = version.indexOf(46, dash);
         return dot < 0 ? version : version.substring(0, dot);
      }
   }

   public static String buildIdentity() {
      return BUILD_IDENTITY;
   }

   public static String cacheEditionFamily() {
      return plain(cacheVersion()) + "+mc" + plain(platform().minecraftVersion());
   }

   public static String cacheEdition() {
      String build = buildIdentity();
      return build.isEmpty() ? cacheEditionFamily() : cacheEditionFamily() + "+" + plain(build);
   }

   private static String plain(String text) {
      return text.replaceAll("[^A-Za-z0-9._-]", "_");
   }

   private static String readBuildIdentity() {
      try {
         String var1;
         try (InputStream stamp = Velorium.class.getResourceAsStream("/velorium-build-identity")) {
            if (stamp == null) {
               return "";
            }

            var1 = new String(stamp.readAllBytes(), StandardCharsets.UTF_8).trim();
         }

         return var1;
      } catch (RuntimeException | IOException var5) {
         return "";
      }
   }

   public static VeloriumPlatform platform() {
      if (platform == null) {
         throw new IllegalStateException("Velorium has not been initialised by a loader module");
      } else {
         return platform;
      }
   }

   public static void initClient(VeloriumPlatform loaderPlatform) {
      if (platform != null) {
         throw new IllegalStateException("Velorium has already been initialised on " + platform.loaderName());
      } else {
         platform = loaderPlatform;
         LOGGER.info(
            "Velorium {} starting on {} {}, Minecraft {}",
            new Object[]{loaderPlatform.modVersion(), loaderPlatform.loaderName(), loaderPlatform.loaderVersion(), loaderPlatform.minecraftVersion()}
         );
      }
   }
}
