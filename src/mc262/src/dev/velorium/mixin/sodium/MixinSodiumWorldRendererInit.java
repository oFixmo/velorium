package dev.velorium.mixin.sodium;

import dev.velorium.HostReport;
import dev.velorium.render.EntityMesh;
import dev.velorium.sodium.TerrainMesh;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   value = {SodiumWorldRenderer.class},
   remap = false
)
public abstract class MixinSodiumWorldRendererInit {
   @Inject(
      method = {"initRenderer"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$settle(CallbackInfo callback) {
      if (!HostReport.otherBackend()) {
         TerrainMesh.settle();
         EntityMesh.settle();
      }
   }
}
