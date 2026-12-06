package dev.velorium.mixin.sodium;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.velorium.pack.program.TerrainPass;
import dev.velorium.render.TerrainDraw;
import dev.velorium.sodium.SodiumPasses;
import java.util.Map;
import net.caffeinemc.mods.sodium.client.gpu.device.backend.DrawBackend;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 26.2 legacy shape (Sodium 0.9.2): begin() still carries the fog parameters
// and the terrain sampler, compileProgram() takes the pass alone — and
// there is no OitStage on 26.2, so the stage == null condition of the 26.3
// form is vacuous here.
@Mixin(
   value = {ShaderChunkRenderer.class},
   remap = false
)
public abstract class MixinShaderChunkRenderer {
   @Shadow
   protected VertexFormat vertexFormat;

   @Inject(
      method = {"begin"},
      at = {@At("HEAD")}
   )
   private void velorium$sampler(TerrainRenderPass pass, FogParameters parameters, GpuSampler terrainSampler, CallbackInfo callback) {
      TerrainDraw.sampler(terrainSampler);
   }

   @Inject(
      method = {"compileProgram"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void velorium$terrain(TerrainRenderPass pass, CallbackInfoReturnable<RenderPipeline> callback) {
      if (DrawBackend.BACKEND != DrawBackend.OPENGL) {
         TerrainPass ours = SodiumPasses.of(pass);
         if (ours != null) {
            RenderPipeline pipeline = TerrainDraw.pipeline(ours, this.vertexFormat, pass.getAtlas());
            if (pipeline != null) {
               callback.setReturnValue(pipeline);
            }
         }
      }
   }

   @Redirect(
      method = {"compileProgram"},
      at = @At(
         value = "INVOKE",
         target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;",
         ordinal = 0
      ),
      require = 1
   )
   private Object velorium$ofThisFormat(Map<?, ?> memo, Object pass) {
      Object found = memo.get(pass);
      return found instanceof RenderPipeline pipeline && !this.vertexFormat.equals(pipeline.getVertexFormatBinding(0)) ? null : found;
   }
}
