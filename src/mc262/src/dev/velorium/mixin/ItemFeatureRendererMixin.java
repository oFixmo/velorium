package dev.velorium.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.SubmittedIdentifiers;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ItemFeatureRenderer.class})
public abstract class ItemFeatureRendererMixin {
   @Inject(
      method = {"prepareSubmit"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$begin(CallbackInfo callback, @Local(argsOnly = true) Submit submit) {
      EntityIdentifiers.restore(((SubmittedIdentifiers)(Object)submit).velorium$identifiers());
   }

   @Inject(
      method = {"prepareSubmit"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(CallbackInfo callback) {
      EntityIdentifiers.clear();
   }
}
