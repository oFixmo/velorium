package dev.velorium.mixin.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.velorium.pack.program.TerrainPass;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.LevelPass;
import dev.velorium.render.TerrainDraw;
import dev.velorium.render.timing.RingTimings;
import dev.velorium.sodium.SodiumPasses;
import net.caffeinemc.mods.sodium.client.gui.SodiumOptions.PerformanceSettings;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.minecraft.client.renderer.oit.OitStage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   value = {DefaultChunkRenderer.class},
   remap = false
)
public abstract class MixinDefaultChunkRenderer {
   @Unique
   @Nullable
   private RenderPass velorium$opened;

   @Inject(
      method = {"rotate"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$rotateBegin(CallbackInfo ci) {
      RingTimings.beginRotate();
   }

   @Inject(
      method = {"rotate"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$rotateEnd(CallbackInfo ci) {
      RingTimings.endRotate();
   }

   @WrapOperation(
      method = {"prepare"},
      at = {@At(
         value = "FIELD",
         target = "Lnet/caffeinemc/mods/sodium/client/gui/SodiumOptions$PerformanceSettings;useBlockFaceCulling:Z"
      )}
   )
   private boolean velorium$shadowFaces(PerformanceSettings settings, Operation<Boolean> original) {
      return !TerrainDraw.drawingShadow() && (Boolean)original.call(new Object[]{settings});
   }

   @ModifyVariable(
      method = {"render"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$pass(
      RenderPass pass,
      ChunkRenderMatrices matrices,
      ChunkRenderListIterable renderLists,
      TerrainRenderPass renderPass,
      CameraTransform camera,
      FogParameters parameters,
      boolean indexedRenderingEnabled,
      RenderPass handed,
      GpuSampler terrainSampler,
      GpuBufferSlice uniformData,
      GpuBuffer sectionTimeInfo,
      @Nullable OitStage stage
   ) {
      this.velorium$opened = null;
      if (dev.velorium.VeloriumMixinPlugin.currentSodium()) {
         // The current ShaderChunkRenderer.begin() takes no sampler to hang
         // the feed on (that is the legacy variant's hook), but render()
         // receives the terrain sampler in both generations, so feed it here.
         TerrainDraw.sampler(terrainSampler);
      }

      if (stage == null && (pass instanceof LevelPass || TerrainDraw.drawingShadow())) {
         TerrainPass ours = SodiumPasses.of(renderPass);
         RenderTarget target = renderPass.getTarget();
         RenderPassDescriptor descriptor = ours == null ? null : TerrainDraw.descriptor(ours, target.getColorTextureView(), target.getDepthTextureView());
         if (descriptor == null) {
            return pass;
         } else {
            this.velorium$opened = GeometryHold.open(RenderSystem.getDevice().createCommandEncoder(), descriptor);
            return this.velorium$opened;
         }
      } else {
         return pass;
      }
   }

   @Inject(
      method = {"render"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$close(CallbackInfo callback) {
      RenderPass opened = this.velorium$opened;
      this.velorium$opened = null;
      if (opened != null) {
         opened.close();
      }
   }
}
