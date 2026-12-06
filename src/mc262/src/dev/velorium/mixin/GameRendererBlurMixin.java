package dev.velorium.mixin;

import dev.velorium.screen.SettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin({GameRenderer.class})
public abstract class GameRendererBlurMixin {
   @ModifyArg(
      method = {"render"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GlobalSettingsUniform;update(IIDJLnet/minecraft/client/DeltaTracker;ILnet/minecraft/world/phys/Vec3;Z)V"
      ),
      index = 5,
      require = 1
   )
   private int velorium$fadeMenuBlur(int radius) {
      return Minecraft.getInstance().gui.screen() instanceof SettingsScreen settings ? Math.min(radius, settings.blurRadius()) : radius;
   }
}
