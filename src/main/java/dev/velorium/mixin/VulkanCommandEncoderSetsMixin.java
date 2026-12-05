package dev.velorium.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.velorium.render.DescriptorSetPools;
import dev.velorium.render.WideSamplerSets;
import org.lwjgl.vulkan.VkWriteDescriptorSet.Buffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({VulkanCommandEncoder.class})
public abstract class VulkanCommandEncoderSetsMixin implements WideSamplerSets.SetAllocator {
   @Shadow
   @Final
   private VulkanDevice device;
   @Shadow
   private long currentSubmitIndex;
   @Unique
   private DescriptorSetPools velorium$setPools;

   @Override
   public long velorium$allocateSet(long setLayout, Buffer writes) {
      if (this.velorium$setPools == null) {
         this.velorium$setPools = new DescriptorSetPools(this.device, 2);
      }

      return this.velorium$setPools.allocate(this.velorium$slot(), setLayout, writes);
   }

   @Inject(
      method = {"submit"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandPool;reset()V"
      )}
   )
   private void velorium$resetSets(CallbackInfo callback) {
      if (this.velorium$setPools != null) {
         this.velorium$setPools.reset(this.velorium$slot());
      }
   }

   @Inject(
      method = {"destroy"},
      at = {@At("TAIL")},
      require = 1
   )
   private void velorium$destroySets(CallbackInfo callback) {
      if (this.velorium$setPools != null) {
         this.velorium$setPools.destroy();
         this.velorium$setPools = null;
      }
   }

   @Unique
   private int velorium$slot() {
      return (int)(this.currentSubmitIndex % 2L);
   }
}
