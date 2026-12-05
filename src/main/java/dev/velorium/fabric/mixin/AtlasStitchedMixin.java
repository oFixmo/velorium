package dev.velorium.fabric.mixin;

import dev.velorium.render.pbr.PbrAtlases;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader.Preparations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({TextureAtlas.class})
public abstract class AtlasStitchedMixin {
   @Inject(
      method = {"upload"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$stitched(Preparations preparations, CallbackInfo ci) {
      TextureAtlas atlas = (TextureAtlas)(Object)this;
      PbrAtlases.stitched(atlas.location(), atlas.getTexture(), preparations.regions().values());
   }
}
