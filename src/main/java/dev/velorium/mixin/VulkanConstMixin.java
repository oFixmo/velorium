package dev.velorium.mixin;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import dev.velorium.render.TextureUsage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({VulkanConst.class})
public abstract class VulkanConstMixin {
   @Inject(
      method = {"textureUsageToVk(ILcom/mojang/renderpearl/api/GpuFormat;)I"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private static void velorium$storageUsage(int usage, GpuFormat format, CallbackInfoReturnable<Integer> info) {
      if (TextureUsage.storageRequested()) {
         info.setReturnValue(info.getReturnValueI() | 8);
      }
   }
}
