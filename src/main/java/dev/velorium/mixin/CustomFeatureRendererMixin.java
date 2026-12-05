package dev.velorium.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.SubmittedIdentifiers;
import java.util.List;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({CustomFeatureRenderer.class})
public abstract class CustomFeatureRendererMixin {
   @Inject(
      method = {"buildGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "getVertexBuilder(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"
      )}
   )
   private void velorium$begin(FeatureFrameContext context, List<Submit> submits, CallbackInfo callback, @Local Submit submit) {
      BlockEntityGeometry.building(((BlockEntityOrigin)(Object)submit).velorium$fromBlockEntity());
      EntityIdentifiers.restore(((SubmittedIdentifiers)(Object)submit).velorium$identifiers());
   }

   @Inject(
      method = {"buildGroup"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(FeatureFrameContext context, List<Submit> submits, CallbackInfo callback) {
      BlockEntityGeometry.building(false);
      EntityIdentifiers.clear();
   }
}
