package dev.velorium.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.velorium.mixin.access.BlockEntityRenderStateAccessor;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockStateIds;
import dev.velorium.render.EntityIdentifiers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({BlockEntityRenderDispatcher.class})
public abstract class BlockEntityRenderDispatcherMixin {
   @Inject(
      method = {"submit"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$begin(BlockEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo callback) {
      BlockEntityGeometry.submitting(true);
      EntityIdentifiers.blockEntity(BlockStateIds.id(((BlockEntityRenderStateAccessor)state).velorium$blockState()));
   }

   @Inject(
      method = {"submit"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(BlockEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo callback) {
      BlockEntityGeometry.submitting(false);
      EntityIdentifiers.blockEntity(0);
   }
}
