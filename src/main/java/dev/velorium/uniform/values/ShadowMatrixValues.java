package dev.velorium.uniform.values;

import dev.velorium.uniform.UniformCatalog;
import dev.velorium.uniform.UniformShape;

public final class ShadowMatrixValues {
   private ShadowMatrixValues() {
   }

   public static void register(UniformCatalog.Builder builder) {
      builder.add("shadowModelView", UniformShape.MAT4, (world, out) -> out.set(world.shadowModelView()));
      builder.add("shadowModelViewInverse", UniformShape.MAT4, (world, out) -> out.set(world.shadowModelViewInverse()));
      builder.add("shadowProjection", UniformShape.MAT4, (world, out) -> out.set(world.shadowProjection()));
      builder.add("shadowProjectionInverse", UniformShape.MAT4, (world, out) -> out.set(world.shadowProjectionInverse()));
   }
}
