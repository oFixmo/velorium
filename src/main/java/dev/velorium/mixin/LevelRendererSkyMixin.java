package dev.velorium.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.velorium.render.SkyDraw;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LevelRenderer.class})
public abstract class LevelRendererSkyMixin {
   @Inject(
      method = {"addSkyPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;)V", "addSkyPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Matrix4fc;)V"},
      require = 1,
      at = {@At("HEAD")},
      cancellable = true
   )
   private void velorium$sky(CallbackInfo callback, @Local(argsOnly = true) CameraRenderState cameraState) {
      if (cameraState.fogType != FogType.NONE && !SkyDraw.serves()) {
         callback.cancel();
      }
   }
}
