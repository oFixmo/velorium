package dev.velorium.glsl;

import java.util.List;

public final class GameTransforms {
   public static final List<String> BLOCK = List.of(
      "layout(std140) uniform DynamicTransforms {",
      "\tmat4 of_GameModelView;",
      "\tmat4 of_GameTextureMatrix;",
      "\tvec4 of_GameColorModulator;",
      "\tvec3 of_GameModelOffset;",
      "};"
   );

   private GameTransforms() {
   }
}
