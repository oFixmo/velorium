package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import dev.velorium.render.GlyphIntensity;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({VulkanGpuTextureView.class})
public abstract class VulkanGpuTextureViewMixin {
   @WrapOperation(
      method = {"<init>"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/VkImageViewCreateInfo;format(I)Lorg/lwjgl/vulkan/VkImageViewCreateInfo;"
      )}
   )
   private VkImageViewCreateInfo velorium$intensity(VkImageViewCreateInfo info, int format, Operation<VkImageViewCreateInfo> original) {
      VkImageViewCreateInfo built = (VkImageViewCreateInfo)original.call(new Object[]{info, format});
      if (GlyphIntensity.swizzling()) {
         built.components().r(3).g(3).b(3).a(3);
      }

      return built;
   }
}
