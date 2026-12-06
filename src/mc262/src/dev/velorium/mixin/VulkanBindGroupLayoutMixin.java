package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vulkan.VulkanBindGroupLayout;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.texture.CustomImages;
import dev.velorium.render.GeometryStage;
import dev.velorium.render.WideSamplerSets;
import dev.velorium.render.storage.StorageBuffers;
import dev.velorium.render.storage.StorageImages;
import java.nio.LongBuffer;
import java.util.List;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAllocationCallbacks;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

// 26.2 only: the descriptor-set layout is built here, from the compiled
// modules' entries, rather than inside the pipeline factory as on 26.3 —
// so the storage-type remaps, the geometry stage flag and the wide-set
// bookkeeping that VulkanRenderPipelineMixin does on 26.3 live in this
// class on 26.2. The entry list is the name source the 26.3 form read out
// of the pipeline's uniform descriptions.
@Mixin({VulkanBindGroupLayout.class})
public abstract class VulkanBindGroupLayoutMixin {
   @Unique
   private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

   @WrapOperation(
      method = {"create"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/List;get(I)Ljava/lang/Object;",
         ordinal = 0
      )}
   )
   private static Object velorium$entry(List<?> entries, int index, Operation<Object> original) {
      Object entry = original.call(new Object[]{entries, index});
      if (entry instanceof VulkanBindGroupLayout.Entry described) {
         CURRENT.set(described.name());
      }

      return entry;
   }

   @WrapOperation(
      method = {"create"},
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
      method = {"create"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;stageFlags(I)Lorg/lwjgl/vulkan/VkDescriptorSetLayoutBinding;"
      )}
   )
   private static VkDescriptorSetLayoutBinding velorium$stageFlags(
      VkDescriptorSetLayoutBinding binding, int flags, Operation<VkDescriptorSetLayoutBinding> original, @Local(argsOnly = true) String name
   ) {
      if (GeometryStage.hasPending(name) || GeometryStage.buildingHere()) {
         flags |= 8;
      }

      return (VkDescriptorSetLayoutBinding)original.call(new Object[]{binding, flags});
   }

   @WrapOperation(
      method = {"create"},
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
      @Local(argsOnly = true) String name
   ) {
      CURRENT.remove();
      boolean allocated = WideSamplerSets.dropPush(info, name);
      int result = (Integer)original.call(new Object[]{device, info, allocator, handle});
      if (result == 0) {
         WideSamplerSets.created(handle.get(0), allocated);
      }

      return result;
   }
}
