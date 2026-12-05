package dev.velorium.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.ParticleDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({FrontendRenderPass.class})
public abstract class RenderPassMixin {
   @Inject(
      method = {"close"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$keep(CallbackInfo callback) {
      if (GeometryHold.keep((RenderPass)this)) {
         callback.cancel();
      }
   }

   @ModifyVariable(
      method = {"setPipeline"},
      at = @At("HEAD"),
      argsOnly = true,
      require = 1
   )
   private CompiledRenderPipeline velorium$particlePipeline(CompiledRenderPipeline compiled) {
      RenderPipeline game = GraphicsApi.descriptionOf(compiled);
      if (game == null) {
         return compiled;
      } else {
         RenderPipeline chosen = ParticleDraw.pipeline((RenderPass)this, game);
         if (chosen == game) {
            return compiled;
         } else {
            CompiledRenderPipeline ours = GraphicsApi.compiledFor(chosen);
            return ours == null ? compiled : ours;
         }
      }
   }

   @Inject(
      method = {"setUniform(Ljava/lang/String;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;)V"},
      at = {@At("TAIL")},
      require = 1
   )
   private void velorium$particleAtlas(String name, GpuTextureView view, GpuSampler sampler, CallbackInfo callback) {
      ParticleDraw.texture((RenderPass)this, name, view, sampler);
   }
}
