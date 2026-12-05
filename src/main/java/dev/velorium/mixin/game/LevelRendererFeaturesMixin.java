package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.render.EntityDraw;
import dev.velorium.render.GameRender;
import dev.velorium.render.LevelPass;
import dev.velorium.render.PackChain;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({LevelRenderer.class})
public abstract class LevelRendererFeaturesMixin {
   @WrapOperation(
      method = {"executeClassicTransparency"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeTranslucent(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"
      )}
   )
   private void velorium$layer(PreparedFrame frame, RenderPass pass, Operation<Void> original) {
      RenderPass layer = GameRender.featuresPass();
      if (layer == null) {
         original.call(new Object[]{frame, pass});
      } else {
         try {
            original.call(new Object[]{frame, layer});
         } finally {
            layer.close();
         }
      }
   }

   @WrapMethod(
      method = {"executeSeeThrough"},
      require = 1
   )
   private void velorium$seeThrough(PreparedFrame frame, RenderTarget target, Operation<Void> original) {
      if (!PackChain.drawingPack()) {
         original.call(new Object[]{frame, target});
      } else {
         GpuTextureView colour = target.getColorTextureView();
         CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
         Supplier<String> label = () -> "See through features";
         Supplier<RenderPass> opener = () -> encoder.createRenderPass(label, colour, Optional.empty(), null, OptionalDouble.empty());
         EntityDraw.translucentFeatures(true);

         try {
            RenderPass pass = LevelPass.open(opener.get(), colour, null, opener);

            try {
               RenderSystem.bindDefaultUniforms(pass);
               frame.executeSeeThrough(pass);
            } catch (Throwable var16) {
               if (pass != null) {
                  try {
                     pass.close();
                  } catch (Throwable var15) {
                     var16.addSuppressed(var15);
                  }
               }

               throw var16;
            }

            if (pass != null) {
               pass.close();
            }
         } finally {
            EntityDraw.translucentFeatures(false);
         }
      }
   }
}
