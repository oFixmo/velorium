package dev.velorium.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.velorium.render.EntityMesh;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// 26.2: getVertexFormatBindings returns a VertexFormat[] array (26.3: List).
@Mixin({RenderPipeline.class})
public abstract class RenderPipelineMixin {
   @Unique
   @Nullable
   private VertexFormat[] velorium$carried;

   @Inject(
      method = {"getVertexFormatBindings"},
      at = {@At("RETURN")},
      cancellable = true,
      require = 1
   )
   private void velorium$bindings(CallbackInfoReturnable<VertexFormat[]> callback) {
      if (EntityMesh.carrying()) {
         VertexFormat[] declared = (VertexFormat[])callback.getReturnValue();
         if (declared != null) {
            VertexFormat[] carried = this.velorium$carried;
            if (carried == null) {
               carried = exchange((RenderPipeline)(Object)this, declared);
               this.velorium$carried = carried;
            }

            callback.setReturnValue(carried);
         }
      }
   }

   @Inject(
      method = {"getVertexFormatBinding"},
      at = {@At("RETURN")},
      cancellable = true,
      require = 1
   )
   private void velorium$binding(int bindingIndex, CallbackInfoReturnable<VertexFormat> callback) {
      callback.setReturnValue(EntityMesh.binding((RenderPipeline)(Object)this, (VertexFormat)callback.getReturnValue()));
   }

   @Unique
   private static VertexFormat[] exchange(RenderPipeline pipeline, VertexFormat[] declared) {
      VertexFormat[] carried = (VertexFormat[])declared.clone();
      boolean moved = false;

      for (int binding = 0; binding < carried.length; binding++) {
         VertexFormat one = EntityMesh.binding(pipeline, carried[binding]);
         moved = moved || one != carried[binding];
         carried[binding] = one;
      }

      return moved ? carried : declared;
   }
}
