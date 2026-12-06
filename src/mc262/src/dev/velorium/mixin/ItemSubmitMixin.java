package dev.velorium.mixin;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.SubmittedIdentifiers;
import java.util.List;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer.Submit;
import net.minecraft.client.renderer.item.ItemStackRenderState.FoilType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Submit.class})
public abstract class ItemSubmitMixin implements SubmittedIdentifiers {
   @Unique
   private long velorium$identifiers;

   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$capture(
      Pose pose,
      ItemDisplayContext displayContext,
      int lightCoords,
      int overlayCoords,
      int outlineColor,
      int[] tintLayers,
      List<BakedQuad> quads,
      FoilType foilType,
      CallbackInfo callback
   ) {
      this.velorium$identifiers = EntityIdentifiers.packed();
   }

   @Override
   public long velorium$identifiers() {
      return this.velorium$identifiers;
   }
}
