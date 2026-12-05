package dev.velorium.render.storage;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import dev.velorium.mixin.access.CommandEncoderAccessor;
import dev.velorium.mixin.access.VulkanCommandEncoderAccessor;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkMemoryBarrier2;
import org.lwjgl.vulkan.VkMemoryBarrier2.Buffer;

public final class GpuRecording {
   private GpuRecording() {
   }

   public static void endPass(CommandEncoder encoder) {
      if (((CommandEncoderAccessor)encoder).velorium$backend() instanceof VulkanCommandEncoder vulkan) {
         if (((VulkanCommandEncoderAccessor)vulkan).velorium$currentRenderPass() != null) {
            vulkan.submitRenderPass();
         }
      }
   }

   public static void destroyLater(Runnable destruction) {
      GpuDevice device = RenderSystem.tryGetDevice();
      if ((device == null ? null : ((CommandEncoderAccessor)device.createCommandEncoder()).velorium$backend()) instanceof VulkanCommandEncoder vulkan) {
         vulkan.queueForDestroy(destruction::run);
      }
   }

   static void beforeTransfer(VkCommandBuffer commands, MemoryStack stack) {
      Buffer barrier = VkMemoryBarrier2.calloc(1, stack).sType$Default();
      barrier.srcStageMask(38912L);
      barrier.srcAccessMask(30064775168L);
      barrier.dstStageMask(4096L);
      barrier.dstAccessMask(6144L);
      VkDependencyInfo dependency = VkDependencyInfo.calloc(stack).sType$Default();
      dependency.pMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, dependency);
   }

   static void afterTransfer(VkCommandBuffer commands, MemoryStack stack) {
      Buffer barrier = VkMemoryBarrier2.calloc(1, stack).sType$Default();
      barrier.srcStageMask(4096L);
      barrier.srcAccessMask(4096L);
      barrier.dstStageMask(34816L);
      barrier.dstAccessMask(30064771072L);
      VkDependencyInfo dependency = VkDependencyInfo.calloc(stack).sType$Default();
      dependency.pMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, dependency);
   }

   static void betweenTransfers(VkCommandBuffer commands, MemoryStack stack) {
      Buffer barrier = VkMemoryBarrier2.calloc(1, stack).sType$Default();
      barrier.srcStageMask(4096L);
      barrier.srcAccessMask(4096L);
      barrier.dstStageMask(4096L);
      barrier.dstAccessMask(6144L);
      VkDependencyInfo dependency = VkDependencyInfo.calloc(stack).sType$Default();
      dependency.pMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, dependency);
   }
}
