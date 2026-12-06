package dev.velorium.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.ParticleDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2 form: the pass is the concrete systems class, setPipeline takes the
// pipeline description itself (the compiled form is the device's own
// business), and the texture hook is bindTexture, not setUniform.
@Mixin({RenderPass.class})
public abstract class RenderPassMixin {

   @Inject(
      method = {"close"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$keep(CallbackInfo callback) {
      if (GeometryHold.keep((RenderPass)(Object)this)) {
         callback.cancel();
      }
   }

   @ModifyVariable(
      method = {"setPipeline"},
      at = @At("HEAD"),
      argsOnly = true,
      require = 1
   )
   private RenderPipeline velorium$particlePipeline(RenderPipeline game) {
      RenderPipeline chosen = ParticleDraw.pipeline((RenderPass)(Object)this, game);
      return chosen == null ? game : chosen;
   }

   @Inject(
      method = {"bindTexture(Ljava/lang/String;Lcom/mojang/blaze3d/textures/GpuTextureView;Lcom/mojang/blaze3d/textures/GpuSampler;)V"},
      at = {@At("TAIL")},
      require = 1
   )
   private void velorium$particleAtlas(String name, GpuTextureView view, GpuSampler sampler, CallbackInfo callback) {
      ParticleDraw.texture((RenderPass)(Object)this, name, view, sampler);
   }
}
