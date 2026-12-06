package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.velorium.render.PackChain;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({GameRenderer.class})
public abstract class GameRendererWarmupMixin {
   @WrapOperation(
      method = {"render"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"
      )}
   )
   private void velorium$skipLevelWhilePackWarms(GameRenderer renderer, net.minecraft.client.DeltaTracker tracker, Operation<Void> original) {
      if (!PackChain.beforeLevel() && !PackChain.warming()) {
         original.call(new Object[]{renderer, tracker});
      } else {
         PackChain.pumpWarmup();
      }
   }
}
