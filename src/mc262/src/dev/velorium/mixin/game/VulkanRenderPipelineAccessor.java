package dev.velorium.mixin.game;

import com.mojang.blaze3d.vulkan.VulkanBindGroupLayout;
import com.mojang.blaze3d.vulkan.VulkanRenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 26.2: VulkanRenderPipeline carries a VulkanBindGroupLayout record (whose
// handle() is the VkDescriptorSetLayout) instead of a raw layout field.
@Mixin({VulkanRenderPipeline.class})
public interface VulkanRenderPipelineAccessor {
   @Accessor("layout")
   VulkanBindGroupLayout velorium$layout();
}
