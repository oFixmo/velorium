package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import dev.velorium.uniform.WorldState;

interface DumpedProgram {
   String label();

   String path();

   String decoded(WorldState var1);

   boolean compile(GpuDevice var1);

   boolean compiled();

   void forgetCompiled();

   default boolean warmAhead(AheadCompiler compiler) {
      return false;
   }

   default void discardAhead() {
   }
}
