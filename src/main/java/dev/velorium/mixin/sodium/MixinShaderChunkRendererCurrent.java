package dev.velorium.mixin.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.velorium.pack.program.TerrainPass;
import dev.velorium.render.TerrainDraw;
import dev.velorium.sodium.SodiumPasses;
import java.util.Map;
import net.caffeinemc.mods.sodium.client.gpu.device.backend.DrawBackend;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The current-generation twin of MixinShaderChunkRenderer, for Sodium builds
 * whose ShaderChunkRenderer.compileProgram takes a
 * ShaderCompilationParameters (the 0.9.4 line). Applied only when
 * VeloriumMixinPlugin reads that shape from the running Sodium; the legacy
 * class covers the other shape, and the two never apply together.
 *
 * Two shape differences drive this class's form:
 *
 * - The current begin() takes no sampler, so the sampler feed the legacy
 *   class hangs on begin() cannot live here. DefaultChunkRenderer.render()
 *   receives the terrain sampler in both generations, so when this variant
 *   is the applied one, MixinDefaultChunkRenderer feeds
 *   TerrainDraw.sampler from there instead.
 * - ShaderCompilationParameters is a protected nested type, so no handler
 *   outside Sodium's package can name it in a signature. The legacy pair of
 *   hooks (a cancellable HEAD inject that substitutes the pack pipeline,
 *   plus a redirect that vetoes memo entries of the wrong vertex format)
 *   therefore collapses into one wrap of the memo lookup itself: in this
 *   generation compileProgram reaches its first Map.get only on the
 *   stage == null path, and returning a pipeline there is exactly what the
 *   HEAD inject achieved, while passing the memo's answer through the same
 *   format veto reproduces the redirect.
 */
@Mixin(
   value = {ShaderChunkRenderer.class},
   remap = false
)
public abstract class MixinShaderChunkRendererCurrent {
   @Shadow
   protected VertexFormat vertexFormat;

   @WrapOperation(
      method = {"compileProgram"},
      at = @At(
         value = "INVOKE",
         target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;",
         ordinal = 0
      ),
      require = 1
   )
   private Object velorium$terrain(Map<?, ?> memo, Object pass, Operation<Object> original) {
      if (DrawBackend.BACKEND != DrawBackend.OPENGL && pass instanceof TerrainRenderPass terrainPass) {
         TerrainPass ours = SodiumPasses.of(terrainPass);
         if (ours != null) {
            RenderPipeline pipeline = TerrainDraw.pipeline(ours, this.vertexFormat, terrainPass.getAtlas());
            if (pipeline != null) {
               return pipeline;
            }
         }
      }

      Object found = original.call(new Object[]{memo, pass});
      return found instanceof RenderPipeline pipeline && !this.vertexFormat.equals(pipeline.getVertexFormatBinding(0)) ? null : found;
   }
}
