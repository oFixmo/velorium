package dev.velorium.mixin;

import dev.velorium.render.BiomeClassifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Biomes.class})
public abstract class BiomesMixin {
   @Inject(
      method = {"register"},
      at = {@At("TAIL")},
      require = 1
   )
   private static void velorium$record(String name, CallbackInfoReturnable<ResourceKey<Biome>> cir) {
      BiomeClassifier.record((ResourceKey<Biome>)cir.getReturnValue());
   }
}
