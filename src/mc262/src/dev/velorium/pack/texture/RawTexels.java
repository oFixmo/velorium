package dev.velorium.pack.texture;

import dev.velorium.pack.model.PixelFormat;
import dev.velorium.pack.model.PixelType;
import java.util.Set;

public final class RawTexels {
   public static final int CHANNELS = 4;
   static final int ALPHA = 3;
   private static final Set<PixelType> TYPES = Set.of(PixelType.UNSIGNED_BYTE, PixelType.UNSIGNED_SHORT, PixelType.HALF_FLOAT, PixelType.FLOAT);
   private static final Set<PixelFormat> FORMATS = Set.of(PixelFormat.RED, PixelFormat.RG, PixelFormat.RGB, PixelFormat.RGBA);
   private static final int MAX_SIDE = 16384;
   private static final long MAX_BYTES = 134217728L;

   private RawTexels() {
   }

   public static boolean holds(PixelType type, PixelFormat format) {
      return TYPES.contains(type) && FORMATS.contains(format);
   }

   public static boolean fits(int width, int height, int texelBytes) {
      return width <= 16384 && height <= 16384 && (long)width * height * texelBytes <= 134217728L;
   }

   static byte[] one(PixelType type) {
      return switch (type) {
         case UNSIGNED_BYTE -> new byte[]{-1};
         case UNSIGNED_SHORT -> new byte[]{-1, -1};
         case HALF_FLOAT -> new byte[]{0, 60};
         case FLOAT -> new byte[]{0, 0, -128, 63};
         default -> throw new IllegalStateException(type + " is not a type these lay out");
      };
   }
}
