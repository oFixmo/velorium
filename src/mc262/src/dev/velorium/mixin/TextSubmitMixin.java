package dev.velorium.mixin;

import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import net.minecraft.client.gui.Font.DisplayMode;
import net.minecraft.client.renderer.feature.TextFeatureRenderer.Submit;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2 form: Submit is a record here whose canonical constructor carries
// the text and its colours directly — there is no Content object.
@Mixin({Submit.class})
public abstract class TextSubmitMixin implements BlockEntityOrigin {
   @Unique
   private boolean velorium$blockEntity;

   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$capture(
      Matrix4fc pose,
      float x,
      float y,
      FormattedCharSequence string,
      boolean dropShadow,
      DisplayMode displayMode,
      int lightCoords,
      int color,
      int backgroundColor,
      int outlineColor,
      CallbackInfo callback
   ) {
      this.velorium$blockEntity = BlockEntityGeometry.submitting();
   }

   @Override
   public boolean velorium$fromBlockEntity() {
      return this.velorium$blockEntity;
   }
}
