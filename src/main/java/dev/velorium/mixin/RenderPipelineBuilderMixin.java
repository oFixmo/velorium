package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Builder;
import dev.velorium.render.BufferBlending;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({Builder.class})
public abstract class RenderPipelineBuilderMixin {
   @WrapOperation(
      method = {"build()Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/Optional;equals(Ljava/lang/Object;)Z"
      )}
   )
   private boolean velorium$blendApart(Optional<BlendFunction> current, Object last, Operation<Boolean> original) {
      return (Boolean)original.call(new Object[]{current, last}) || BufferBlending.parting();
   }
}
