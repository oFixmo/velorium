package dev.velorium.mixin;

import dev.velorium.mixin.access.BiomeClimateAccessor;
import dev.velorium.render.BiomeHumidity;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Biome.class})
public abstract class BiomeMixin implements BiomeHumidity {
   @Unique
   private float velorium$downfall;

   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$readDownfall(
      @Coerce Object climate, EnvironmentAttributeMap attributes, BiomeSpecialEffects effects, BiomeGenerationSettings generation, MobSpawnSettings spawns, CallbackInfo callback
   ) {
      this.velorium$downfall = ((BiomeClimateAccessor)climate).velorium$downfall();
   }

   @Override
   public float velorium$downfall() {
      return this.velorium$downfall;
   }
}
