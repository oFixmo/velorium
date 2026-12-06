package dev.velorium.mixin;

import dev.velorium.render.PackChain;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({PreparedFrame.class})
public abstract class LevelRendererMixin {
   @Inject(
      method = {"executeAlwaysOnTop"},
      at = {@At("HEAD")},
      require = 1
   )
   // 26.2: the always-on-top phase is a PreparedFrame method.
   private void velorium$scene(CallbackInfo callback) {
      PackChain.markSceneDepth();
   }
}
