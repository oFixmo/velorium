package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.velorium.render.RenderScale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GameRenderer.class})
public abstract class GameRendererScaleMixin {
   @Shadow
   public abstract RenderTarget mainRenderTarget();

   @Inject(
      method = {"render"},
      at = {@At("HEAD")}
   )
   private void velorium$recover(CallbackInfo ci) {
      RenderScale.recover(this.mainRenderTarget());
   }

   @Inject(
      method = {"extract"},
      at = {@At("HEAD")}
   )
   private void velorium$frameIntent(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
      Minecraft minecraft = Minecraft.getInstance();
      RenderScale.frameIntent(minecraft.isGameLoadFinished() && advanceGameTime && minecraft.level != null);
   }

   @WrapOperation(
      method = {"render"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V"
      )}
   )
   private void velorium$scaleWorld(
      CommandEncoder encoder, GpuTexture colour, Vector4fc clearColour, GpuTexture depth, double clearDepth, Operation<Void> original
   ) {
      RenderTarget main = this.mainRenderTarget();
      if (RenderScale.beginWorld(main)) {
         original.call(new Object[]{encoder, main.getColorTexture(), clearColour, main.getDepthTexture(), clearDepth});
      } else {
         original.call(new Object[]{encoder, colour, clearColour, depth, clearDepth});
      }
   }

   @WrapOperation(
      method = {"render"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearDepthTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V"
      )}
   )
   private void velorium$unscaleWorld(CommandEncoder encoder, GpuTexture depth, double clearDepth, Operation<Void> original) {
      RenderTarget main = this.mainRenderTarget();
      RenderScale.endWorld(main, encoder);
      original.call(new Object[]{encoder, main == null ? depth : main.getDepthTexture(), clearDepth});
   }
}
