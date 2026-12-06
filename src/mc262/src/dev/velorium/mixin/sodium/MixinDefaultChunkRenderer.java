package dev.velorium.mixin.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import dev.velorium.VeloriumMixinPlugin;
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
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2 form: DefaultChunkRenderer.render() takes no RenderPass here —
// Sodium creates the pass itself, through the command encoder's descriptor
// overload. So instead of swapping a handed pass, this primes the
// GeometryHold at render HEAD: the encoder mixin then answers Sodium's own
// createRenderPass with the held pass (the leftover path), and the hold is
// closed again at RETURN. The block-face-culling read also lives in
// render() itself on this line, not in a prepare() method.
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
      method = {"render"},
      at = {@At(
         value = "FIELD",
         target = "Lnet/caffeinemc/mods/sodium/client/gui/SodiumOptions$PerformanceSettings;useBlockFaceCulling:Z"
      )}
   )
   private boolean velorium$shadowFaces(PerformanceSettings settings, Operation<Boolean> original) {
      return !TerrainDraw.drawingShadow() && (Boolean)original.call(new Object[]{settings});
   }

   @Inject(
      method = {"render"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$feed(
      ChunkRenderMatrices matrices,
      ChunkRenderListIterable renderLists,
      TerrainRenderPass renderPass,
      CameraTransform camera,
      FogParameters parameters,
      boolean indexedRenderingEnabled,
      GpuSampler terrainSampler,
      GpuBufferSlice uniformData,
      GpuBuffer sectionTimeInfo,
      CallbackInfo callback
   ) {
      this.velorium$opened = null;
      if (VeloriumMixinPlugin.currentSodium()) {
         // The current ShaderChunkRenderer.begin() takes no sampler to hang
         // the feed on (that is the legacy variant's hook), but render()
         // receives the terrain sampler in both generations, so feed it here.
         TerrainDraw.sampler(terrainSampler);
      }
   }

   // The hold opens here, not at HEAD: Sodium chooses the terrain program
   // inside super.begin(), so TerrainDraw only knows this pass's descriptor
   // once begin() has run — which is just before the pass is created.
   @Inject(
      method = {"render"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;",
         shift = At.Shift.BEFORE
      )},
      require = 1
   )
   private void velorium$begin(
      ChunkRenderMatrices matrices,
      ChunkRenderListIterable renderLists,
      TerrainRenderPass renderPass,
      CameraTransform camera,
      FogParameters parameters,
      boolean indexedRenderingEnabled,
      GpuSampler terrainSampler,
      GpuBufferSlice uniformData,
      GpuBuffer sectionTimeInfo,
      CallbackInfo callback
   ) {

      // 26.2: there is no handed LevelPass umbrella for Sodium terrain on
      // this version (Sodium cancels renderGroup and draws on its own), so
      // the 26.3 gate on LevelPass.holding() can never open the hold here.
      // TerrainDraw.descriptor() itself returns null unless a live pack
      // terrain draw serves this pass, which is the real discrimination.
      {
         TerrainPass ours = SodiumPasses.of(renderPass);
         RenderTarget target = renderPass.getTarget();
         RenderPassDescriptor descriptor = ours == null ? null : TerrainDraw.descriptor(ours, target.getColorTextureView(), target.getDepthTextureView());
         if (descriptor != null) {
            this.velorium$opened = GeometryHold.open(RenderSystem.getDevice().createCommandEncoder(), descriptor);
         }
      }
   }

   @Inject(
      method = {"render"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$close(
      ChunkRenderMatrices matrices,
      ChunkRenderListIterable renderLists,
      TerrainRenderPass renderPass,
      CameraTransform camera,
      FogParameters parameters,
      boolean indexedRenderingEnabled,
      GpuSampler terrainSampler,
      GpuBufferSlice uniformData,
      GpuBuffer sectionTimeInfo,
      CallbackInfo callback
   ) {
      RenderPass opened = this.velorium$opened;
      this.velorium$opened = null;
      if (opened != null) {
         opened.close();
      }
   }
}
