package dev.velorium.mixin;

import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.SubmittedIdentifiers;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.Submit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Submit.class})
public abstract class ModelSubmitMixin implements BlockEntityOrigin, SubmittedIdentifiers {
   @Unique
   private boolean velorium$blockEntity;
   @Unique
   private long velorium$identifiers;

   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$capture(CallbackInfo callback) {
      this.velorium$blockEntity = BlockEntityGeometry.submitting();
      this.velorium$identifiers = EntityIdentifiers.packed();
   }

   @Override
   public boolean velorium$fromBlockEntity() {
      return this.velorium$blockEntity;
   }

   @Override
   public long velorium$identifiers() {
      return this.velorium$identifiers;
   }
}
