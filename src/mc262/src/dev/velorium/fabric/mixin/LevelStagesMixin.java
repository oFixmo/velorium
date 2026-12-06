package dev.velorium.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.textures.GpuSampler;
import dev.velorium.platform.EngineStages;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// 26.2: the whole main-pass sequence (solid terrain, solid features,
// translucent features, translucent terrain) runs inside the frame-graph
// lambda of LevelRenderer.addMainPass; there are no executeSolid /
// executeTranslucent methods on LevelRenderer itself, and PreparedFrame's
// phase methods take no pass.
@Mixin({LevelRenderer.class})
public abstract class LevelStagesMixin {
   @WrapOperation(
      method = {"lambda$addMainPass$0"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/blaze3d/textures/GpuSampler;)V",
         ordinal = 0
      )},
      require = 1
   )
   private void velorium$afterOpaqueBlocks(
      ChunkSectionsToRender sections, ChunkSectionLayerGroup group, GpuSampler sampler, Operation<Void> original
   ) {
      original.call(new Object[]{sections, group, sampler});
      EngineStages.afterOpaqueBlocks();
   }

   @WrapOperation(
      method = {"lambda$addMainPass$0"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeSolid()V"
      )},
      require = 1
   )
   private void velorium$afterOpaqueFeatures(PreparedFrame frame, Operation<Void> original) {
      original.call(new Object[]{frame});
      EngineStages.afterOpaqueFeatures();
   }

   @WrapOperation(
      method = {"lambda$addMainPass$0"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeTranslucent()V"
      )},
      require = 1
   )
   private void velorium$afterTranslucentFeatures(PreparedFrame frame, Operation<Void> original) {
      original.call(new Object[]{frame});
      EngineStages.afterTranslucentFeatures();
   }
}
