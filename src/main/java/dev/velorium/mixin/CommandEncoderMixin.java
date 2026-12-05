package dev.velorium.mixin;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.LevelPass;
import dev.velorium.render.timing.PassTimings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({FrontendCommandEncoder.class})
public abstract class CommandEncoderMixin {
   @Inject(
      method = {"createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$flushHold(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
      LevelPass.suspendCurrent();
      RenderPass leftover = GeometryHold.leftover(descriptor);
      if (leftover != null) {
         cir.setReturnValue(leftover);
      } else {
         if (!GeometryHold.opening()) {
            GeometryHold.flush(descriptor.label());
         }
      }
   }

   @Inject(
      method = {"createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/backend/api/CommandEncoderBackend;createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/backend/api/RenderPassBackend;"
      )},
      require = 1
   )
   private void velorium$openPass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
      PassTimings.open((CommandEncoder)this, descriptor.label());
   }

   @Inject(
      method = {"submitRenderPass"},
      at = {@At("TAIL")},
      require = 1
   )
   private void velorium$closePass(CallbackInfo ci) {
      PassTimings.close((CommandEncoder)this);
   }

   @Inject(
      method = {"clearColorTexture"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$clearColour(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a texture clear");
      PassTimings.censusClear();
   }

   @Inject(
      method = {"clearDepthTexture"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$clearDepth(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a texture clear");
      PassTimings.censusClear();
   }

   @Inject(
      method = {"clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$clearColourAndDepth(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a texture clear");
      PassTimings.censusClear();
   }

   @Inject(
      method = {"clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;DIIIII)V"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$clearColourAndDepthRegion(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a texture clear");
      PassTimings.censusClear();
   }

   @Inject(
      method = {"createFence"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$fence(CallbackInfoReturnable<?> cir) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a fence");
   }

   @Inject(
      method = {"copyTextureToTexture"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$copyTexture(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a texture copy");
      PassTimings.censusCopy();
   }

   @Inject(
      method = {"writeToBuffer(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Ljava/nio/ByteBuffer;)V", "copyToBuffer(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;)V", "writeToTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIII)V", "writeToTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;Ljava/nio/ByteBuffer;IIIIII)V", "copyBufferToTexture(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;IIIILcom/mojang/renderpearl/api/textures/GpuTexture;IIIIII)V", "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;I)V", "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V"},
      at = {@At("HEAD")},
      require = 7
   )
   private void velorium$transfer(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flushIdle(() -> "a buffer or texture transfer");
   }
}
