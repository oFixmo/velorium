package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.LevelPass;
import dev.velorium.render.ParticleDraw;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer.Submit;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.Unique;

// 26.2 form: executeGroup is handed no pass here — the renderer creates
// its own, through the command encoder's convenience overload. So the
// dedicated particle pass is substituted at that creation call instead of
// at the method boundary; the wrap method only keeps the bookkeeping
// (closing the held pass the renderer's own close cannot end, and ending
// the group).
@Mixin({QuadParticleFeatureRenderer.class})
public abstract class QuadParticleFeatureRendererMixin {
   @Unique
   private RenderPass velorium$drawn;

   @WrapMethod(
      method = {"executeGroup"},
      require = 1
   )
   private void velorium$group(
      FeatureFrameContext context,
      int groupIndex,
      List<Submit> submits,
      boolean strictlyOrdered,
      Operation<Void> original
   ) {
      this.velorium$drawn = null;

      try {
         original.call(new Object[]{context, groupIndex, submits, strictlyOrdered});
      } finally {
         try {
            if (this.velorium$drawn != null) {
               this.velorium$drawn.close();
               this.velorium$drawn = null;
            }
         } finally {
            ParticleDraw.endGroup();
         }
      }
   }

   @WrapOperation(
      method = {"executeGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"
      )}
   )
   private RenderPass velorium$pass(
      CommandEncoder encoder,
      Supplier<String> label,
      GpuTextureView colour,
      Optional<Vector4fc> clear,
      GpuTextureView depth,
      OptionalDouble clearDepth,
      Operation<RenderPass> original,
      @Local(argsOnly = true) List<Submit> submits
   ) {
      if (!LevelPass.holding() || submits.isEmpty()) {
         return (RenderPass)original.call(new Object[]{encoder, label, colour, clear, depth, clearDepth});
      } else {
         boolean translucent = submits.getFirst().translucent();
         RenderPipeline pipeline = ParticleDraw.group(translucent, colour, depth);
         if (pipeline == null) {
            return (RenderPass)original.call(new Object[]{encoder, label, colour, clear, depth, clearDepth});
         } else {
            RenderPassDescriptor descriptor = ParticleDraw.descriptor();
            if (descriptor == null) {
               return (RenderPass)original.call(new Object[]{encoder, label, colour, clear, depth, clearDepth});
            } else {
               RenderPass drawn = GeometryHold.open(encoder, descriptor);
               ParticleDraw.opened(drawn);
               this.velorium$drawn = drawn;
               return drawn;
            }
         }
      }
   }
}
