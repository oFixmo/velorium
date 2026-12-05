package dev.velorium.mixin.game;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.velorium.render.GraphicsApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RenderSystem.class})
public abstract class RenderSystemMixin {
   @Inject(
      method = {"setCurrentPipelineCache"},
      at = {@At("HEAD")},
      require = 1
   )
   private static void velorium$purge(PipelineCache cache, CallbackInfoReturnable<PipelineCache> callback) {
      GraphicsApi.purge();
   }

   @Inject(
      method = {"getCompiledPipelineNullable"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private static void velorium$ours(RenderPipeline pipeline, CallbackInfoReturnable<CompiledRenderPipeline> callback) {
      CompiledRenderPipeline ours = GraphicsApi.held(pipeline);
      if (ours != null) {
         callback.setReturnValue(ours);
      }
   }

   @Inject(
      method = {"getCompiledPipelineNullable"},
      at = {@At("RETURN")},
      require = 1
   )
   private static void velorium$note(RenderPipeline pipeline, CallbackInfoReturnable<CompiledRenderPipeline> callback) {
      GraphicsApi.noteGameCompiled(pipeline, (CompiledRenderPipeline)callback.getReturnValue());
   }
}
