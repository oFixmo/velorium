package dev.velorium.fabric.mixin;

import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import dev.velorium.platform.EngineStages;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LevelRenderer.class})
public abstract class FrameGraphMixin {
   @Inject(
      method = {"render"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$frameGraphSetup(
      GraphicsResourceAllocator allocator,
      net.minecraft.client.DeltaTracker deltaTracker,
      boolean renderOutline,
      CameraRenderState cameraState,
      org.joml.Matrix4fc projectionMatrix,
      GpuBufferSlice terrainFog,
      Vector4f fogColor,
      boolean shouldRenderSky,
      CallbackInfo ci
   ) {
      EngineStages.frameGraphSetup(cameraState.viewRotationMatrix, cameraState.pos);
   }
}
