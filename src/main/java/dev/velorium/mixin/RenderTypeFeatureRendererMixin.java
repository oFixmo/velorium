package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.velorium.render.BlockEntityGeometry;
import dev.velorium.render.BlockEntityOrigin;
import dev.velorium.render.EntityDraw;
import java.util.List;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer.Draw;
import net.minecraft.client.renderer.StagedVertexBuffer.ExecuteInfo;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
         target = "Lnet/minecraft/client/renderer/rendertype/PreparedRenderType;drawFromBuffer(Lnet/minecraft/client/renderer/StagedVertexBuffer$ExecuteInfo;Lcom/mojang/renderpearl/api/commands/RenderPass;)V"
      )}
   )
   private void velorium$draw(PreparedRenderType renderType, ExecuteInfo info, RenderPass pass, Operation<Void> original) {
      if (!EntityDraw.draw(renderType, info)) {
         original.call(new Object[]{renderType, info, pass});
      }
   }

   @Inject(
      method = {"executeGroup"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$close(
      FeatureFrameContext context, @Nullable OitStage stage, RenderPass pass, int groupIndex, List<?> submits, boolean strictlyOrdered, CallbackInfo callback
   ) {
      EntityDraw.endGroup();
   }
}
