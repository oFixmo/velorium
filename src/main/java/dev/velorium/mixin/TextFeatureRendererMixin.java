package dev.velorium.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.feature.TextFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({TextFeatureRenderer.class})
public abstract class TextFeatureRendererMixin {
   @Inject(
      method = {"buildGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/TextFeatureRenderer$Submit;content()Lnet/minecraft/client/renderer/feature/TextFeatureRenderer$Content;"
      )}
   )
   private void velorium$begin(FeatureFrameContext context, List<Submit> submits, CallbackInfo callback, @Local Submit submit) {
      BlockEntityGeometry.building(((BlockEntityOrigin)(Object)submit).velorium$fromBlockEntity());
   }

   @Inject(
      method = {"buildGroup"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(FeatureFrameContext context, List<Submit> submits, CallbackInfo callback) {
      BlockEntityGeometry.building(false);
   }
}
