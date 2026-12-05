package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.velorium.render.CloudDraw;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.LevelPass;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({CloudRenderer.class})
public abstract class CloudRendererMixin {
   @Unique
   @Nullable
   private RenderPipeline velorium$pipeline;
   @Unique
   @Nullable
   private RenderPass velorium$opened;

   @ModifyVariable(
      method = {"render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$open(RenderPass pass, CloudStatus cloudStatus) {
      this.velorium$pipeline = null;
      this.velorium$opened = null;
      if (pass instanceof LevelPass level) {
         this.velorium$pipeline = CloudDraw.pipeline(cloudStatus == CloudStatus.FANCY);
         RenderPassDescriptor descriptor = this.velorium$pipeline == null ? null : CloudDraw.descriptor(level.colour(), level.depth());
         if (descriptor == null) {
            return pass;
         } else {
            this.velorium$opened = GeometryHold.open(RenderSystem.getDevice().createCommandEncoder(), descriptor);
            return this.velorium$opened;
         }
      } else {
         return pass;
      }
   }

   @Inject(
      method = {"render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V"},
      require = 1,
      at = {@At("RETURN")}
   )
   private void velorium$close(CallbackInfo callback) {
      RenderPass opened = this.velorium$opened;
      this.velorium$opened = null;
      this.velorium$pipeline = null;
      if (opened != null) {
         opened.close();
      }
   }

   @WrapOperation(
      method = {"render(Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setPipeline(Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;)V"
      )}
   )
   private void velorium$pipeline(RenderPass pass, CompiledRenderPipeline compiled, Operation<Void> original) {
      RenderPipeline ours = this.velorium$pipeline;
      CompiledRenderPipeline chosen = ours == null ? null : GraphicsApi.compiledFor(ours);
      original.call(new Object[]{pass, chosen == null ? compiled : chosen});
   }

   @WrapOperation(
      method = {"render(Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;drawIndexed(IIIII)V"
      )}
   )
   private void velorium$draw(RenderPass pass, int indexCount, int instanceCount, int firstIndex, int vertexOffset, int firstInstance, Operation<Void> original) {
      RenderPipeline ours = this.velorium$pipeline;
      if (ours != null) {
         CloudDraw.bind(pass, ours);
      }

      original.call(new Object[]{pass, indexCount, instanceCount, firstIndex, vertexOffset, firstInstance});
   }
}
