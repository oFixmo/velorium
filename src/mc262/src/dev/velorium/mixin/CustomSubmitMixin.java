package dev.velorium.mixin;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.SubmittedIdentifiers;
import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer.Submit;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Submit.class})
public abstract class CustomSubmitMixin implements BlockEntityOrigin, SubmittedIdentifiers {
   @Unique
   private boolean velorium$blockEntity;
   @Unique
   private long velorium$identifiers;

   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$capture(Pose pose, RenderType renderType, CustomGeometryRenderer renderer, CallbackInfo callback) {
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
