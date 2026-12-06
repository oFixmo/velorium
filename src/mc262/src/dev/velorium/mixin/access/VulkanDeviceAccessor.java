package dev.velorium.mixin.access;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanRenderPipeline;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 26.2 only: the Vulkan device's compiled-pipeline cache, the seat of what
// RenderSystem.getCompiledPipelineNullable answers on 26.3.
@Mixin({VulkanDevice.class})
public interface VulkanDeviceAccessor {
   @Accessor("pipelineCache")
   Map<RenderPipeline, VulkanRenderPipeline> velorium$pipelineCache();
}
