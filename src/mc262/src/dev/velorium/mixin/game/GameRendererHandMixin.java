package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.velorium.render.HandDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// 26.2 form: the hand renderer is ItemInHandRenderer and its submission
// takes the player directly — there is no render-state hand object here.
@Mixin({GameRenderer.class})
public abstract class GameRendererHandMixin {
   @WrapOperation(
      method = {"renderItemInHand"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;submitHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V"
      )}
   )
   private void velorium$moveTheHand(
      ItemInHandRenderer renderer,
      float partialTicks,
      PoseStack poseStack,
      SubmitNodeCollector collector,
      LocalPlayer player,
      int light,
      Operation<Void> original
   ) {
      if (!HandDraw.diverted()) {
         original.call(new Object[]{renderer, partialTicks, poseStack, collector, player, light});
      }
   }
}
