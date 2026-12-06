package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.PackNameIds;
import dev.velorium.render.TerrainDraw;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.ZombieVillagerRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState.ShadowPiece;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({EntityRenderDispatcher.class})
public abstract class EntityRenderDispatcherMixin {
   @Inject(
      method = {"submit"},
      at = {@At("HEAD")},
      require = 1
   )
   private <S extends EntityRenderState> void velorium$begin(
      S state, CameraRenderState camera, double x, double y, double z, PoseStack poseStack, SubmitNodeCollector collector, CallbackInfo callback
   ) {
      EntityIdentifiers.entity(velorium$identify(state));
   }

   @Inject(
      method = {"submit"},
      at = {@At("RETURN")},
      require = 1
   )
   private <S extends EntityRenderState> void velorium$end(
      S state, CameraRenderState camera, double x, double y, double z, PoseStack poseStack, SubmitNodeCollector collector, CallbackInfo callback
   ) {
      EntityIdentifiers.entity(0);
      EntityIdentifiers.item(0);
   }

   @WrapWithCondition(
      method = {"submit"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitShadow(Lcom/mojang/blaze3d/vertex/PoseStack;FLjava/util/List;)V"
      )},
      require = 1
   )
   private static boolean velorium$keepGroundOval(SubmitNodeCollector collector, PoseStack poseStack, float radius, List<ShadowPiece> pieces) {
      return !TerrainDraw.shadowMapServed();
   }

   private static int velorium$identify(EntityRenderState state) {
      if (state instanceof ZombieVillagerRenderState villager && villager.isConverting && PackNameIds.namesConvertingVillager()) {
         return PackNameIds.convertingVillager();
      } else {
         return state instanceof AvatarRenderState avatar
               && PackNameIds.namesCurrentPlayer()
               && Minecraft.getInstance().getCameraEntity() instanceof AbstractClientPlayer camera
               && camera.getId() == avatar.id
            ? PackNameIds.currentPlayer()
            : PackNameIds.entity(state.entityType);
      }
   }
}
