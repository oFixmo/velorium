package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityMark;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityDraw;
import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer.Draw;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
   targets = {"net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group"}
)
public abstract class RenderTypeFeatureRendererGroupMixin {
   @Shadow
   @Final
   private List<Draw> draws;
   @Shadow
   private Draw lastDraw;

   @Inject(
      method = {"getVertexBuilder"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$breakTheRun(RenderType renderType, CallbackInfoReturnable<VertexConsumer> callback) {
      if (this.lastDraw != null && EntityDraw.wanted() && ((BlockEntityOrigin)this.lastDraw).velorium$fromBlockEntity() != BlockEntityGeometry.building()) {
         this.lastDraw = null;
      }
   }

   @WrapOperation(
      method = {"getOrAddDraw"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/StagedVertexBuffer;appendDraw(Lcom/mojang/renderpearl/api/vertex/VertexFormat;Lcom/mojang/renderpearl/api/pipeline/PrimitiveTopology;Lcom/mojang/blaze3d/vertex/VertexSorting;)Lnet/minecraft/client/renderer/StagedVertexBuffer$Draw;"
      )}
   )
   private Draw velorium$mark(StagedVertexBuffer buffer, VertexFormat format, PrimitiveTopology topology, VertexSorting sorting, Operation<Draw> original) {
      Draw draw = (Draw)original.call(new Object[]{buffer, format, topology, sorting});
      ((BlockEntityMark)draw).velorium$fromBlockEntity(BlockEntityGeometry.building());
      return draw;
   }

   @WrapOperation(
      method = {"getOrAddDraw"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/List;indexOf(Ljava/lang/Object;)I"
      )}
   )
   private int velorium$keepApart(List<?> types, Object prepared, Operation<Integer> original) {
      int found = (Integer)original.call(new Object[]{types, prepared});
      if (found != -1 && EntityDraw.wanted()) {
         return ((BlockEntityOrigin)this.draws.get(found)).velorium$fromBlockEntity() == BlockEntityGeometry.building() ? found : -1;
      } else {
         return found;
      }
   }
}
