package dev.velorium.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.velorium.render.CapturedProjection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ProjectionMatrixBuffer.class})
public class ProjectionMatrixBufferMixin {
   @Inject(
      method = {"getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"},
      at = {@At("HEAD")}
   )
   private void velorium$capture(Matrix4f projectionMatrix, CallbackInfoReturnable<GpuBufferSlice> callback) {
      CapturedProjection.capture(projectionMatrix);
   }
}
