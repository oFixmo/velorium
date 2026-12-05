package dev.velorium.sodium;

import dev.velorium.Velorium;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Which of Sodium's two camera-fraction conventions the running build uses.
 *
 * <p>Sodium splits the camera position into an integer part and a fractional
 * part, and the fractional part has to reach the terrain vertices exactly
 * once. The 0.9.3-beta.2-and-later builds (and the 0.9.3 release and the
 * 0.9.4 line) keep it out of the per-region translation and subtract it in
 * the chunk shader itself, through the {@code u_CameraOffset} uniform. The
 * earlier builds (0.9.2, 0.9.3-beta.1) fold it into the per-region
 * translation instead, and their chunk shader subtracts nothing.
 *
 * <p>Velorium's terrain reconstruction reads the per-region translation
 * from Sodium's own draw data, so it has to match the convention of the
 * build underneath: subtract the fractional offset itself only when
 * Sodium's translation does not already carry it. Getting this wrong
 * subtracts the fraction twice, which displaces all terrain by exactly
 * the fractional part of the camera position — invisible while standing
 * still, a snap-back judder while moving, and enough to make a pack's
 * voxeliser reject every vertex it is fed. The convention is read off
 * Sodium's own chunk shader, so it follows the build that is actually
 * running rather than a version number.
 */
public final class SodiumCameraConvention {
   private static final String SHADER_RESOURCE = "assets/sodium/shaders/blocks/block_layer_opaque.vsh";
   private static Boolean carriesFraction;

   private SodiumCameraConvention() {
   }

   public static synchronized boolean translationCarriesFraction() {
      if (carriesFraction == null) {
         carriesFraction = decide();
      }

      return carriesFraction;
   }

   private static boolean decide() {
      String source = readShader();
      if (source == null) {
         Velorium.logger()
            .warn(
               "Sodium's chunk shader could not be read, so the terrain reconstruction keeps subtracting the fractional camera offset itself, as the current Sodium builds require"
            );
         return false;
      } else if (source.contains("u_CameraOffset")) {
         Velorium.logger()
            .info(
               "This Sodium build subtracts the fractional camera offset in its chunk shader, so the terrain reconstruction subtracts it the same way"
            );
         return false;
      } else {
         Velorium.logger()
            .info(
               "This Sodium build already carries the fractional camera offset in its per-region translation, so the terrain reconstruction does not subtract it a second time"
            );
         return true;
      }
   }

   private static String readShader() {
      ClassLoader[] loaders = {
         SodiumCameraConvention.class.getClassLoader(), Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader()
      };

      for (ClassLoader loader : loaders) {
         if (loader != null) {
            try (InputStream stream = loader.getResourceAsStream(SHADER_RESOURCE)) {
               if (stream != null) {
                  return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
               }
            } catch (RuntimeException | java.io.IOException ignored) {
            }
         }
      }

      return null;
   }
}
