package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.velorium.render.CameraBob;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GameRenderer.class})
public abstract class GameRendererMixin {
   @WrapOperation(
      method = {"renderLevel"},
      at = {@At(
         value = "INVOKE",
         target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;"
      )}
   )
   private Matrix4f velorium$bob(Matrix4f projection, Matrix4fc bob, Operation<Matrix4f> original) {
      CameraBob.take(bob);
      return (Matrix4f)original.call(new Object[]{projection, bob});
   }

   @WrapOperation(
      method = {"renderLevel"},
      require = 2,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/joml/Matrix4f;rotate(FLorg/joml/Vector3fc;)Lorg/joml/Matrix4f;"
      )}
   )
   private Matrix4f velorium$spin(Matrix4f projection, float angle, Vector3fc axis, Operation<Matrix4f> original) {
      CameraBob.rotate(angle, axis);
      return (Matrix4f)original.call(new Object[]{projection, angle, axis});
   }

   @WrapOperation(
      method = {"renderLevel"},
      at = {@At(
         value = "INVOKE",
         target = "Lorg/joml/Matrix4f;scale(FFF)Lorg/joml/Matrix4f;"
      )}
   )
   private Matrix4f velorium$skew(Matrix4f projection, float x, float y, float z, Operation<Matrix4f> original) {
      CameraBob.scale(x, y, z);
      return (Matrix4f)original.call(new Object[]{projection, x, y, z});
   }
}
