package dev.velorium.pack.target;

import java.util.Set;

public final class SamplerTypes {
   private static final String SAMPLER = "sampler";
   private static final Set<String> BINDABLE = Set.of(
      "1D",
      "1DShadow",
      "1DArray",
      "1DArrayShadow",
      "2D",
      "2DShadow",
      "2DArray",
      "2DArrayShadow",
      "2DMS",
      "2DMSArray",
      "Cube",
      "CubeShadow",
      "CubeArray",
      "CubeArrayShadow",
      "3D"
   );

   private SamplerTypes() {
   }

   public static boolean refused(String type) {
      String shape = shapeOf(type);
      return shape != null && !BINDABLE.contains(shape);
   }

   public static String shapeOf(String type) {
      String name = type;
      if (type.startsWith("i") || type.startsWith("u")) {
         name = type.substring(1);
      }

      return name.startsWith("sampler") ? name.substring("sampler".length()) : null;
   }
}
