package dev.velorium.sodium;

import dev.velorium.pack.program.TerrainPass;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;

public final class SodiumPasses {
   private SodiumPasses() {
   }

   public static TerrainPass of(TerrainRenderPass pass) {
      if (pass == DefaultTerrainRenderPasses.SOLID) {
         return TerrainPass.SOLID;
      } else if (pass == DefaultTerrainRenderPasses.CUTOUT) {
         return TerrainPass.CUTOUT;
      } else {
         return pass == DefaultTerrainRenderPasses.TRANSLUCENT ? TerrainPass.TRANSLUCENT : null;
      }
   }
}
