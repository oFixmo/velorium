package dev.velorium.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import dev.velorium.render.MipmapCommands;
import dev.velorium.render.timing.PassBarrier;
import java.util.function.Supplier;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageMemoryBarrier2;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkMemoryBarrier2;
import org.lwjgl.vulkan.VkViewport;
import org.lwjgl.vulkan.VkMemoryBarrier2.Buffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({VulkanCommandEncoder.class})
public abstract class VulkanCommandEncoderMixin implements MipmapCommands {
   @Shadow
   private VulkanRenderPass currentRenderPass;
   @Unique
   private Supplier<String> velorium$closingLabel;

   @Invoker("commandBuffer")
   abstract VkCommandBuffer velorium$commandBuffer();

   @Inject(
      method = {"submitRenderPass"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$rememberLabel(CallbackInfo ci) {
      this.velorium$closingLabel = this.currentRenderPass == null ? null : this.currentRenderPass.getLabel();
   }

   @Redirect(
      method = {"submitRenderPass"},
      at = @At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"
      ),
      require = 1
   )
   private void velorium$afterPass(VulkanCommandEncoder self, MemoryStack stack) {
      Supplier<String> label = this.velorium$closingLabel;
      this.velorium$closingLabel = null;
      VkCommandBuffer commands = this.velorium$commandBuffer();
      if (label != null && !PassBarrier.full() && velorium$ours(label)) {
         velorium$framebufferBarrier(commands, stack);
      } else {
         VulkanCommandEncoder.memoryBarrier(commands, stack);
      }
   }

   @Unique
   private static boolean velorium$ours(Supplier<String> label) {
      String name = label.get();
      return name != null && name.startsWith("Velorium");
   }

   @Unique
   private static void velorium$framebufferBarrier(VkCommandBuffer commands, MemoryStack stack) {
      // The access scopes also carry the shader buffer class (SHADER_WRITE
      // out, SHADER_READ | SHADER_WRITE in): a pack pass can write a storage
      // buffer and a later pass read it back, and that pair's only intervening
      // barrier is this one — the same bits PackCompute's barriers carry for
      // the compute handoffs. Widened 2026-12-05 (PASS2 scope 2); before that
      // the scopes named image and attachment accesses only, so a storage
      // buffer written by one pass was not made available to the next on a
      // driver with real caches.
      Buffer barrier = VkMemoryBarrier2.calloc(1, stack)
         .sType$Default()
         .srcStageMask(1672L)
         .srcAccessMask(17179870528L)
         .dstStageMask(7560L)
         .dstAccessMask(30064779232L);
      VkDependencyInfo info = VkDependencyInfo.calloc(stack).sType$Default().pMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, info);
   }

   @Override
   public boolean velorium$generateMipmaps(GpuTexture texture) {
      if (this.currentRenderPass == null && texture instanceof VulkanGpuTexture image) {
         int levels = texture.getMipLevels();
         if (levels > 1 && !texture.isClosed()) {
            int aspect = VulkanConst.formatAspectMask(texture.getFormat());
            boolean colour = (aspect & 1) != 0;
            int filter = colour && !integer(texture) ? 1 : 0;
            long vkImage = image.vkImage();
            boolean wide = PassBarrier.full();
            MemoryStack stack = MemoryStack.stackPush();

            try {
               VkCommandBuffer commands = this.velorium$commandBuffer();

               for (int level = 1; level < levels; level++) {
                  int srcWidth = Math.max(1, texture.getWidth(level - 1));
                  int srcHeight = Math.max(1, texture.getHeight(level - 1));
                  int dstWidth = Math.max(1, texture.getWidth(level));
                  int dstHeight = Math.max(1, texture.getHeight(level));
                  org.lwjgl.vulkan.VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
                  region.srcSubresource().aspectMask(aspect).mipLevel(level - 1).baseArrayLayer(0).layerCount(1);
                  region.dstSubresource().aspectMask(aspect).mipLevel(level).baseArrayLayer(0).layerCount(1);
                  region.srcOffsets(0).set(0, 0, 0);
                  region.srcOffsets(1).set(srcWidth, srcHeight, 1);
                  region.dstOffsets(0).set(0, 0, 0);
                  region.dstOffsets(1).set(dstWidth, dstHeight, 1);
                  VK12.vkCmdBlitImage(commands, vkImage, 1, vkImage, 1, region, filter);
                  if (wide) {
                     VulkanCommandEncoder.memoryBarrier(commands, stack);
                  } else if (level + 1 < levels) {
                     velorium$transferBarrier(commands, stack, vkImage, aspect, level);
                  }
               }

               if (!wide) {
                  velorium$chainTailBarrier(commands, stack);
               }
            } catch (Throwable var19) {
               if (stack != null) {
                  try {
                     stack.close();
                  } catch (Throwable var18) {
                     var19.addSuppressed(var18);
                  }
               }

               throw var19;
            }

            if (stack != null) {
               stack.close();
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   @Override
   public boolean velorium$viewport(int width, int height) {
      if (this.currentRenderPass != null && width > 0 && height > 0) {
         MemoryStack stack = MemoryStack.stackPush();

         try {
            org.lwjgl.vulkan.VkViewport.Buffer viewport = VkViewport.calloc(1, stack).x(0.0F).y(0.0F).width(width).height(height).minDepth(0.0F).maxDepth(1.0F);
            VK12.vkCmdSetViewport(this.velorium$commandBuffer(), 0, viewport);
         } catch (Throwable var7) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var6) {
                  var7.addSuppressed(var6);
               }
            }

            throw var7;
         }

         if (stack != null) {
            stack.close();
         }

         return true;
      } else {
         return false;
      }
   }

   @Unique
   private static void velorium$transferBarrier(VkCommandBuffer commands, MemoryStack stack, long image, int aspect, int mip) {
      VkImageSubresourceRange range = VkImageSubresourceRange.calloc(stack).aspectMask(aspect).baseMipLevel(mip).levelCount(1).baseArrayLayer(0).layerCount(1);
      org.lwjgl.vulkan.VkImageMemoryBarrier2.Buffer barrier = VkImageMemoryBarrier2.calloc(1, stack)
         .sType$Default()
         .srcStageMask(4096L)
         .srcAccessMask(4096L)
         .dstStageMask(4096L)
         .dstAccessMask(2048L)
         .oldLayout(1)
         .newLayout(1)
         .srcQueueFamilyIndex(-1)
         .dstQueueFamilyIndex(-1)
         .image(image)
         .subresourceRange(range);
      VkDependencyInfo info = VkDependencyInfo.calloc(stack).sType$Default().pImageMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, info);
   }

   @Unique
   private static void velorium$chainTailBarrier(VkCommandBuffer commands, MemoryStack stack) {
      Buffer barrier = VkMemoryBarrier2.calloc(1, stack)
         .sType$Default()
         .srcStageMask(4096L)
         .srcAccessMask(4096L)
         .dstStageMask(8072L)
         .dstAccessMask(12884909952L);
      VkDependencyInfo info = VkDependencyInfo.calloc(stack).sType$Default().pMemoryBarriers(barrier);
      KHRSynchronization2.vkCmdPipelineBarrier2KHR(commands, info);
   }

   @Unique
   private static boolean integer(GpuTexture texture) {
      return switch (texture.getFormat().componentType()) {
         case UINT_8, SINT_8, UINT_16, SINT_16, UINT_32, SINT_32 -> true;
         default -> false;
      };
   }
}
