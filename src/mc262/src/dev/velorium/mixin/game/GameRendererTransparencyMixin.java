package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.velorium.render.PackChain;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({GameRenderState.class})
public abstract class GameRendererTransparencyMixin {
   @ModifyReturnValue(
      method = {"useShaderTransparency"},
      at = {@At("RETURN")},
      require = 1
   )
   private boolean velorium$classicUnderPack(boolean improved) {
      // 26.2: the transparency mode lives on GameRenderState.
      return improved && !PackChain.drawingPack();
   }
}
