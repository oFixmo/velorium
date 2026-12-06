package dev.velorium.mixin;

import com.mojang.blaze3d.vulkan.VulkanCommandEncoder;
import com.mojang.blaze3d.vulkan.VulkanRenderPass;
import dev.velorium.render.timing.TransferProbe;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({VulkanCommandEncoder.class})
public abstract class VulkanCommandEncoderTransferMixin {
   @Shadow
   private VulkanRenderPass currentRenderPass;

   @Unique
   private Supplier<String> velorium$open() {
      return this.currentRenderPass == null ? null : this.currentRenderPass.getLabel();
   }

   @Inject(
      method = {"writeToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Ljava/nio/ByteBuffer;)V"},
      at = {@At("HEAD")}
   )
   private void velorium$writeToBuffer(CallbackInfo ci) {
      TransferProbe.seen("writeToBuffer", this.velorium$open());
   }

   @Inject(
      method = {"copyToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"},
      at = {@At("HEAD")}
   )
   private void velorium$copyToBuffer(CallbackInfo ci) {
      TransferProbe.seen("copyToBuffer", this.velorium$open());
   }

   @Inject(
      method = {"writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Ljava/nio/ByteBuffer;IIIIII)V"},
      at = {@At("HEAD")}
   )
   private void velorium$writeToTexture(CallbackInfo ci) {
      TransferProbe.seen("writeToTexture", this.velorium$open());
   }

   @Inject(
      method = {"copyBufferToTexture(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;IIIILcom/mojang/blaze3d/textures/GpuTexture;IIIIII)V"},
      at = {@At("HEAD")}
   )
   private void velorium$copyBufferToTexture(CallbackInfo ci) {
      TransferProbe.seen("copyBufferToTexture", this.velorium$open());
   }

   @Inject(
      method = {"copyTextureToBuffer(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V"},
      at = {@At("HEAD")}
   )
   private void velorium$copyTextureToBuffer(CallbackInfo ci) {
      TransferProbe.seen("copyTextureToBuffer", this.velorium$open());
   }

   @Inject(
      method = {"copyTextureToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/textures/GpuTexture;IIIIIII)V"},
      at = {@At("HEAD")}
   )
   private void velorium$copyTextureToTexture(CallbackInfo ci) {
      TransferProbe.seen("copyTextureToTexture", this.velorium$open());
   }

   @Inject(
      method = {"clearColorTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lorg/joml/Vector4fc;)V"},
      at = {@At("HEAD")}
   )
   private void velorium$clearColorTexture(CallbackInfo ci) {
      TransferProbe.seen("clearColorTexture", this.velorium$open());
   }

   @Inject(
      method = {"clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"},
      at = {@At("HEAD")}
   )
   private void velorium$clearDepthTexture(CallbackInfo ci) {
      TransferProbe.seen("clearDepthTexture", this.velorium$open());
   }

   @Inject(
      method = {"clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/blaze3d/textures/GpuTexture;D)V"},
      at = {@At("HEAD")}
   )
   private void velorium$clearColorAndDepthTextures(CallbackInfo ci) {
      TransferProbe.seen("clearColorAndDepthTextures", this.velorium$open());
   }

   @Inject(
      method = {"clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/blaze3d/textures/GpuTexture;DIIII)V"},
      at = {@At("HEAD")}
   )
   private void velorium$clearColorAndDepthRegion(CallbackInfo ci) {
      TransferProbe.seen("clearColorAndDepthTextures (region)", this.velorium$open());
   }

   @Inject(
      method = {"createRenderPass(Lcom/mojang/blaze3d/systems/RenderPassDescriptor;)Lcom/mojang/blaze3d/systems/RenderPassBackend;"},
      at = {@At("HEAD")}
   )
   private void velorium$createRenderPass(CallbackInfoReturnable<?> cir) {
      TransferProbe.seen("createRenderPass", this.velorium$open());
   }
}
