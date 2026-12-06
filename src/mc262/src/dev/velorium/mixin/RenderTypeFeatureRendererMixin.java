package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityDraw;
import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer.Draw;
import net.minecraft.client.renderer.StagedVertexBuffer.ExecuteInfo;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2 form: executeGroup takes no stage and no pass here, and
// drawFromBuffer draws from the execute info alone.
@Mixin({RenderTypeFeatureRenderer.class})
public abstract class RenderTypeFeatureRendererMixin {
   @WrapOperation(
      method = {"executeGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/StagedVertexBuffer;getExecuteInfo(Lnet/minecraft/client/renderer/StagedVertexBuffer$Draw;)Lnet/minecraft/client/renderer/StagedVertexBuffer$ExecuteInfo;"
      )}
   )
   private ExecuteInfo velorium$origin(StagedVertexBuffer buffer, Draw draw, Operation<ExecuteInfo> original) {
      BlockEntityGeometry.drawing(((BlockEntityOrigin)draw).velorium$fromBlockEntity());
      return (ExecuteInfo)original.call(new Object[]{buffer, draw});
   }

   @WrapOperation(
      method = {"executeGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/rendertype/PreparedRenderType;drawFromBuffer(Lnet/minecraft/client/renderer/StagedVertexBuffer$ExecuteInfo;)V"
      )}
   )
   private void velorium$draw(PreparedRenderType renderType, ExecuteInfo info, Operation<Void> original) {
      if (!EntityDraw.draw(renderType, info)) {
         original.call(new Object[]{renderType, info});
      }
   }

   @Inject(
      method = {"executeGroup"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$close(
      FeatureFrameContext context, int groupIndex, List<?> submits, boolean strictlyOrdered, CallbackInfo callback
   ) {
      EntityDraw.endGroup();
   }
}
