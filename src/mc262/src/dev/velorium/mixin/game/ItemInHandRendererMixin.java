package dev.velorium.mixin.game;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.velorium.render.HandDraw;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2 form of FirstPersonHandsAndItemsRendererMixin: the per-arm
// submission is ItemInHandRenderer.submitArmWithItem here, and it takes
// the player entity rather than a render state.
@Mixin({ItemInHandRenderer.class})
public abstract class ItemInHandRendererMixin {
   @Inject(
      method = {"submitArmWithItem"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$oneHalfAtATime(
      AbstractClientPlayer player,
      float partialTicks,
      float xRot,
      InteractionHand hand,
      float attack,
      ItemStack itemStack,
      float inverseArmHeight,
      PoseStack poseStack,
      SubmitNodeCollector submitNodeCollector,
      int lightCoords,
      CallbackInfo callback
   ) {
      if (HandDraw.skip(itemStack)) {
         callback.cancel();
      }
   }
}
