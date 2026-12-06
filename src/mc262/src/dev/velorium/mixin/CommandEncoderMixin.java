package dev.velorium.mixin;

import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.CommandEncoder;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.LevelPass;
import dev.velorium.render.timing.PassTimings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({CommandEncoder.class})
public abstract class CommandEncoderMixin {

   @Inject(
      method = {"createRenderPass(Lcom/mojang/blaze3d/systems/RenderPassDescriptor;)Lcom/mojang/blaze3d/systems/RenderPass;"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$flushHold(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
      LevelPass.suspendCurrent();
      RenderPass terrain = GeometryHold.terrain(descriptor);
      if (terrain != null) {
         cir.setReturnValue(terrain);
         return;
      }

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
      method = {"createRenderPass(Lcom/mojang/blaze3d/systems/RenderPassDescriptor;)Lcom/mojang/blaze3d/systems/RenderPass;"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoderBackend;createRenderPass(Lcom/mojang/blaze3d/systems/RenderPassDescriptor;)Lcom/mojang/blaze3d/systems/RenderPassBackend;"
      )},
      require = 1
   )
   private void velorium$openPass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
      PassTimings.open((CommandEncoder)(Object)this, descriptor.label());
   }

   @Inject(
      method = {"submitRenderPass"},
      at = {@At("TAIL")},
      require = 1
   )
   private void velorium$closePass(CallbackInfo ci) {
      PassTimings.close((CommandEncoder)(Object)this);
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
      method = {"clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/blaze3d/textures/GpuTexture;D)V"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$clearColourAndDepth(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flush(() -> "a texture clear");
      PassTimings.censusClear();
   }

   @Inject(
      method = {"clearColorAndDepthTextures(Lcom/mojang/blaze3d/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/blaze3d/textures/GpuTexture;DIIII)V"},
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
      method = {"writeToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Ljava/nio/ByteBuffer;)V", "copyToBuffer(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V", "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIII)V", "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Ljava/nio/ByteBuffer;IIIIII)V", "copyBufferToTexture(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;IIIILcom/mojang/blaze3d/textures/GpuTexture;IIIIII)V", "copyTextureToBuffer(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/buffers/GpuBuffer;JLjava/lang/Runnable;I)V", "copyTextureToBuffer(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V"},
      at = {@At("HEAD")},
      require = 7
   )
   private void velorium$transfer(CallbackInfo ci) {
      LevelPass.suspendCurrent();
      GeometryHold.flushIdle(() -> "a buffer or texture transfer");
   }
}
