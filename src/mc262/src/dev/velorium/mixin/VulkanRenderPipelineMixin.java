package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vulkan.VulkanBindGroupLayout;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanRenderPipeline;
import dev.velorium.Velorium;
import dev.velorium.render.GeometryStage;
import java.util.List;
import org.lwjgl.system.CustomBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo.Buffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 26.2 form: VulkanRenderPipeline.compile is a static factory taking the
// description itself (no CreateInfo), and the descriptor-set layout is
// built earlier, in VulkanBindGroupLayout.create — the layout remaps live
// in VulkanBindGroupLayoutMixin here. What remains in this class is the
// geometry-stage splice: room for one more stage at the calloc, the stage
// itself appended before the flip.
@Mixin({VulkanRenderPipeline.class})
public abstract class VulkanRenderPipelineMixin {
   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkPipelineShaderStageCreateInfo;calloc(ILorg/lwjgl/system/MemoryStack;)Lorg/lwjgl/vulkan/VkPipelineShaderStageCreateInfo$Buffer;"
      )}
   )
   private static Buffer velorium$roomForGeometry(int stages, MemoryStack stack, Operation<Buffer> original, @Local(argsOnly = true) RenderPipeline pipeline) {
      boolean hasGeom = GeometryStage.hasPending(pipeline.getLocation().toString()) || GeometryStage.buildingHere();
      return (Buffer)original.call(new Object[]{hasGeom ? stages + 1 : stages, stack});
   }

   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkPipelineShaderStageCreateInfo$Buffer;flip()Lorg/lwjgl/system/CustomBuffer;"
      )}
   )
   private static CustomBuffer velorium$putGeometry(
      Buffer stages, Operation<CustomBuffer> original, @Local(argsOnly = true) VulkanDevice device, @Local(argsOnly = true) RenderPipeline pipeline
   ) {
      if (GeometryStage.hasPending(pipeline.getLocation().toString()) || GeometryStage.buildingHere()) {
         MemoryStack stack = MemoryStack.stackGet();
         long module = GeometryStage.createDeviceModule(pipeline.getLocation().toString(), device, stack);
         if (module != 0L) {
            stages.put(VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default().stage(8).module(module).pName(stack.UTF8("main")));
            Velorium.logger().info("Attached geometry shader stage to pipeline {}", pipeline.getLocation());
         }
      }

      return (CustomBuffer)original.call(new Object[]{stages});
   }

   @Inject(
      method = {"compile"},
      at = {@At("RETURN")},
      require = 1
   )
   private static void velorium$geometryTaken(
      VulkanDevice device, VulkanBindGroupLayout layout, RenderPipeline pipeline, long vertexModule, long fragmentModule, CallbackInfoReturnable<VulkanRenderPipeline> callback
   ) {
      GeometryStage.taken(pipeline.getLocation().toString());
   }
}
