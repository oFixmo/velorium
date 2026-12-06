package dev.velorium.mixin;

import dev.velorium.render.FaceShading;
import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin({CardinalLighting.class})
public class CardinalLightingMixin {
   @ModifyVariable(
      method = {"byFace"},
      at = @At("HEAD"),
      argsOnly = true,
      require = 1
   )
   private Direction velorium$topFaceWhileAPackShades(Direction face) {
      return FaceShading.dropped() ? Direction.UP : face;
   }
}
