package dev.velorium.mixin.sodium;

import dev.velorium.render.TerrainDraw;
import java.util.IdentityHashMap;
import java.util.Map;
import net.caffeinemc.mods.sodium.client.gpu.device.batch.MultiDrawBatch;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
   value = {RenderRegion.class},
   remap = false
)
public abstract class MixinRenderRegion {
   @Unique
   private final Map<TerrainRenderPass, MultiDrawBatch> velorium$shadowBatches = new IdentityHashMap<>();

   @Inject(
      method = {"getCachedBatch"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void velorium$shadowBatch(TerrainRenderPass pass, CallbackInfoReturnable<MultiDrawBatch> cir) {
      if (TerrainDraw.drawingShadow()) {
         cir.setReturnValue(this.velorium$shadowBatches.computeIfAbsent(pass, var0 -> MultiDrawBatch.newBatch(ModelQuadFacing.COUNT * 256 + 1)));
      }
   }

   @Inject(
      method = {"clearAllCachedBatches"},
      at = {@At("HEAD")}
   )
   private void velorium$clearAll(CallbackInfo ci) {
      for (MultiDrawBatch batch : this.velorium$shadowBatches.values()) {
         batch.clear();
      }
   }

   @Inject(
      method = {"clearCachedBatchFor"},
      at = {@At("HEAD")}
   )
   private void velorium$clearFor(TerrainRenderPass pass, CallbackInfo ci) {
      MultiDrawBatch batch = this.velorium$shadowBatches.get(pass);
      if (batch != null) {
         batch.clear();
      }
   }

   @Inject(
      method = {"delete"},
      at = {@At("HEAD")}
   )
   private void velorium$delete(CallbackInfo ci) {
      for (MultiDrawBatch batch : this.velorium$shadowBatches.values()) {
         batch.delete();
      }

      this.velorium$shadowBatches.clear();
   }
}
