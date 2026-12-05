package dev.velorium.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanQueue.Submission;
import dev.velorium.render.timing.PassTimings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Submission.class})
public abstract class VulkanQueueSubmitMixin {
   @Inject(
      method = {"close"},
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/vulkan/KHRSynchronization2;vkQueueSubmit2KHR(Lorg/lwjgl/vulkan/VkQueue;Lorg/lwjgl/vulkan/VkSubmitInfo2$Buffer;J)I"
      )},
      require = 1
   )
   private void velorium$countSubmit(CallbackInfo callback) {
      PassTimings.censusSubmit();
   }
}
