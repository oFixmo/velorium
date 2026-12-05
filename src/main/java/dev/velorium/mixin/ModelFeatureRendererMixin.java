package dev.velorium.mixin;

import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.SubmittedIdentifiers;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ModelFeatureRenderer.class})
public abstract class ModelFeatureRendererMixin {
   @Inject(
      method = {"prepareModel"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$begin(Submit<?> submit, CallbackInfo callback) {
      BlockEntityGeometry.building(((BlockEntityOrigin)(Object)submit).velorium$fromBlockEntity());
      EntityIdentifiers.restore(((SubmittedIdentifiers)(Object)submit).velorium$identifiers());
   }

   @Inject(
      method = {"prepareModel"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(Submit<?> submit, CallbackInfo callback) {
      BlockEntityGeometry.building(false);
      EntityIdentifiers.clear();
   }
}
