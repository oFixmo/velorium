package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout.UniformDescription;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline.CreateInfo;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import dev.velorium.Velorium;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.texture.CustomImages;
import dev.velorium.render.GeometryStage;
import dev.velorium.render.WideSamplerSets;
import dev.velorium.render.storage.StorageBuffers;
import dev.velorium.render.storage.StorageImages;
import java.nio.LongBuffer;
import java.util.List;
import org.lwjgl.system.CustomBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo.Buffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({VulkanRenderPipeline.class})
public abstract class VulkanRenderPipelineMixin {
   @Unique
   private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/List;get(I)Ljava/lang/Object;",
         ordinal = 0
      )}
   )
   private static Object velorium$uniform(List<?> uniforms, int index, Operation<Object> original) {
      Object uniform = original.call(new Object[]{uniforms, index});
      if (uniform instanceof UniformDescription described) {
         CURRENT.set(described.name());
      }

      return uniform;
   }

   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;descriptorType(I)Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;"
      )}
   )
   private static VkDescriptorSetLayoutBinding velorium$storageType(
      VkDescriptorSetLayoutBinding binding, int type, Operation<VkDescriptorSetLayoutBinding> original
   ) {
      String name = CURRENT.get();
      if (type == 1 && name != null && (StorageImages.storageBinding(name) || CustomImages.storage(name) || TargetName.imageIndex(name).isPresent())) {
         type = 3;
      }

      if (type == 6 && name != null && StorageBuffers.named(name)) {
         type = 7;
      }

      return (VkDescriptorSetLayoutBinding)original.call(new Object[]{binding, type});
   }

   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;stageFlags(I)Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;"
      )}
   )
   private static VkDescriptorSetLayoutBinding velorium$stageFlags(
      VkDescriptorSetLayoutBinding binding, int flags, Operation<VkDescriptorSetLayoutBinding> original, @Local(argsOnly = true) CreateInfo pipeline
   ) {
      if (GeometryStage.hasPending(pipeline.name()) || GeometryStage.buildingHere()) {
         flags |= 8;
      }

      return (VkDescriptorSetLayoutBinding)original.call(new Object[]{binding, flags});
   }

   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VK12;vkCreateDescriptorSetLayout(Lorg/lwjgl/vulkan/VkDevice;Lorg/lwjgl/vulkan/VkDescriptorSetLayoutCreateInfo;Lorg/lwjgl/vulkan/VkAllocationCallbacks;Ljava/nio/LongBuffer;)I"
      )}
   )
   private static int velorium$allocatedSets(
      VkDevice device,
      VkDescriptorSetLayoutCreateInfo info,
      VkAllocationCallbacks allocator,
      LongBuffer handle,
      Operation<Integer> original,
      @Local(argsOnly = true) CreateInfo pipeline
   ) {
      CURRENT.remove();
      boolean allocated = WideSamplerSets.dropPush(info, pipeline.name());
      int result = (Integer)original.call(new Object[]{device, info, allocator, handle});
      if (result == 0) {
         WideSamplerSets.created(handle.get(0), allocated);
      }

      return result;
   }

   @WrapOperation(
      method = {"compile"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkPipelineShaderStageCreateInfo;calloc(ILorg/lwjgl/system/MemoryStack;)Lorg/lwjgl/vulkan/VkPipelineShaderStageCreateInfo$Buffer;"
      )}
   )
   private static Buffer velorium$roomForGeometry(int stages, MemoryStack stack, Operation<Buffer> original, @Local(argsOnly = true) CreateInfo pipeline) {
      boolean hasGeom = GeometryStage.hasPending(pipeline.name()) || GeometryStage.buildingHere();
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
      Buffer stages, Operation<CustomBuffer> original, @Local(argsOnly = true) VulkanDevice device, @Local(argsOnly = true) CreateInfo pipeline
   ) {
      if (GeometryStage.hasPending(pipeline.name()) || GeometryStage.buildingHere()) {
         MemoryStack stack = MemoryStack.stackGet();
         long module = GeometryStage.createDeviceModule(pipeline.name(), device, stack);
         if (module != 0L) {
            stages.put(VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default().stage(8).module(module).pName(stack.UTF8("main")));
            Velorium.logger().info("Attached geometry shader stage to pipeline {}", pipeline.name());
         }
      }

      return (CustomBuffer)original.call(new Object[]{stages});
   }

   @Inject(
      method = {"compile"},
      at = {@At("RETURN")},
      require = 1
   )
   private static void velorium$geometryTaken(VulkanDevice device, CreateInfo info, CallbackInfoReturnable<VulkanRenderPipeline> callback) {
      GeometryStage.taken(info.name());
   }
}
