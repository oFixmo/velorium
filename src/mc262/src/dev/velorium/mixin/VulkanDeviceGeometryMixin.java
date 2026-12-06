package dev.velorium.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import dev.velorium.render.GeometryStage;
import dev.velorium.render.GraphicsApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 26.2 only: the seat PipelineBuilderMixin.begin() hangs on in 26.3's
// pipeline building — here a pipeline's geometry stage is compiled as the
// device starts compiling the pipeline itself, so the splice in
// VulkanRenderPipeline.compile finds it pending.
@Mixin({VulkanDevice.class})
public abstract class VulkanDeviceGeometryMixin {
   @Inject(
      method = {"compilePipeline"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$geometry(RenderPipeline pipeline, ShaderSource source, CallbackInfoReturnable<?> callback) {
      GeometryStage.begin(pipeline);
   }

   // 26.2: the device's caches are plain HashMaps; serialise every compile
   // through GraphicsApi.DEVICE_COMPILE_LOCK (see GraphicsApi).
   @WrapMethod(method = {"precompilePipeline"}, require = 1)
   private CompiledRenderPipeline velorium$serialisePrecompile(RenderPipeline pipeline, ShaderSource source, Operation<CompiledRenderPipeline> original) {
      synchronized (GraphicsApi.DEVICE_COMPILE_LOCK) {
         return (CompiledRenderPipeline)original.call(new Object[]{pipeline, source});
      }
   }

   @WrapMethod(method = {"compilePipeline"}, require = 1)
   private com.mojang.blaze3d.vulkan.VulkanRenderPipeline velorium$serialiseCompile(RenderPipeline pipeline, ShaderSource source, Operation<com.mojang.blaze3d.vulkan.VulkanRenderPipeline> original) {
      synchronized (GraphicsApi.DEVICE_COMPILE_LOCK) {
         return (com.mojang.blaze3d.vulkan.VulkanRenderPipeline)original.call(new Object[]{pipeline, source});
      }
   }
}
