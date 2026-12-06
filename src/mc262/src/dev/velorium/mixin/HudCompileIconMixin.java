package dev.velorium.mixin;

import dev.velorium.screen.CompileCard;
import dev.velorium.screen.VeloriumHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Hud.class})
public abstract class HudCompileIconMixin {
   @Inject(
      method = {"extractRenderState"},
      at = {@At("TAIL")},
      require = 1
   )
   private void velorium$compileIcon(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo callback) {
      CompileCard.extract(graphics);
      VeloriumHud.extract(graphics);
   }
}
