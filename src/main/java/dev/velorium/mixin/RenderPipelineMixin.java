package dev.velorium.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.velorium.render.EntityMesh;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({RenderPipeline.class})
public abstract class RenderPipelineMixin {
   @Unique
   @Nullable
   private List<VertexFormat> velorium$carried;

   @Inject(
      method = {"getVertexFormatBindings"},
      at = {@At("RETURN")},
      cancellable = true,
      require = 1
   )
   private void velorium$bindings(CallbackInfoReturnable<List<VertexFormat>> callback) {
      if (EntityMesh.carrying()) {
         List<VertexFormat> declared = (List<VertexFormat>)callback.getReturnValue();
         if (declared != null) {
            List<VertexFormat> carried = this.velorium$carried;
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
   private static List<VertexFormat> exchange(RenderPipeline pipeline, List<VertexFormat> declared) {
      List<VertexFormat> carried = new ArrayList<>(declared);
      boolean moved = false;

      for (int binding = 0; binding < carried.size(); binding++) {
         VertexFormat one = EntityMesh.binding(pipeline, carried.get(binding));
         moved = moved || one != carried.get(binding);
         carried.set(binding, one);
      }

      return moved ? Collections.unmodifiableList(carried) : declared;
   }
}
