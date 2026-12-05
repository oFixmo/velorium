package dev.velorium.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.PackNameIds;
import net.minecraft.client.renderer.feature.FlameFeatureRenderer;
import net.minecraft.client.renderer.feature.FlameFeatureRenderer.Submit;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({FlameFeatureRenderer.class})
public abstract class FlameFeatureRendererMixin {
   @Inject(
      method = {"prepare"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$begin(Submit submit, VertexConsumer buffer, TextureAtlasSprite first, TextureAtlasSprite second, CallbackInfo callback) {
      EntityIdentifiers.entity(PackNameIds.flame());
   }

   @Inject(
      method = {"prepare"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(Submit submit, VertexConsumer buffer, TextureAtlasSprite first, TextureAtlasSprite second, CallbackInfo callback) {
      EntityIdentifiers.clear();
   }
}
