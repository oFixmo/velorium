package dev.velorium.mixin;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import dev.velorium.render.GeometryHold;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({VulkanDevice.class})
public abstract class VulkanDeviceMixin {
   @Inject(
      method = {"createTexture(Ljava/lang/String;ILcom/mojang/blaze3d/GpuFormat;IIII)Lcom/mojang/blaze3d/textures/GpuTexture;"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$flushBeforeTextureAllocation(CallbackInfoReturnable<GpuTexture> callback) {
      GeometryHold.flushIdle(() -> "texture allocation");
   }

   @Inject(
      method = {"createBuffer(Ljava/util/function/Supplier;ILjava/nio/ByteBuffer;)Lcom/mojang/blaze3d/buffers/GpuBuffer;"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$flushBeforeBufferUpload(CallbackInfoReturnable<GpuBuffer> callback) {
      GeometryHold.flushIdle(() -> "initial buffer upload");
   }
}
