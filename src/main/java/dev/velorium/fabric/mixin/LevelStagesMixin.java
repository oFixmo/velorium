package dev.velorium.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.platform.EngineStages;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({LevelRenderer.class})
public abstract class LevelStagesMixin {
   @WrapOperation(
      method = {"executeSolid"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V"
      )},
      require = 1
   )
   private void velorium$afterOpaqueBlocks(
      ChunkSectionsToRender sections,
      ChunkSectionLayerGroup group,
      RenderPass pass,
      GpuSampler sampler,
      GpuTextureView atlas,
      boolean wireframe,
      Operation<Void> original
   ) {
      original.call(new Object[]{sections, group, pass, sampler, atlas, wireframe});
      EngineStages.afterOpaqueBlocks();
   }

   @WrapOperation(
      method = {"executeSolid"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeSolid(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"
      )},
      require = 1
   )
   private void velorium$afterOpaqueFeatures(PreparedFrame frame, RenderPass pass, Operation<Void> original) {
      original.call(new Object[]{frame, pass});
      EngineStages.afterOpaqueFeatures();
   }

   @WrapOperation(
      method = {"executeClassicTransparency"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeTranslucent(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"
      )},
      require = 1
   )
   private void velorium$afterTranslucentFeatures(PreparedFrame frame, RenderPass pass, Operation<Void> original) {
      original.call(new Object[]{frame, pass});
      EngineStages.afterTranslucentFeatures();
   }
}
