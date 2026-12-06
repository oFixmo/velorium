package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.velorium.render.CloudDraw;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.LevelPass;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2: CloudRenderer.render(int, CloudStatus, ...) receives no handed pass;
// it creates its own "Clouds" pass on the clouds (or main) target. The
// substitution happens at that creation, with views from the held LevelPass,
// mirroring the 26.3 handed-pass flow.
@Mixin({CloudRenderer.class})
public abstract class CloudRendererMixin {
   private static final String RENDER = "render(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V";

   @Unique
   @Nullable
   private RenderPipeline velorium$pipeline;
   @Unique
   @Nullable
   private RenderPass velorium$opened;
   @Unique
   private boolean velorium$fancy;

   @Inject(method = {RENDER}, require = 1, at = {@At("HEAD")})
   private void velorium$note(int cloudHeight, CloudStatus cloudStatus, float cloudHeightOffset, int renderDistance, Vec3 cameraPos, long gameTime, float alpha, CallbackInfo callback) {
      this.velorium$fancy = cloudStatus == CloudStatus.FANCY;
      this.velorium$pipeline = null;
      this.velorium$opened = null;
   }

   @WrapOperation(
      method = {RENDER},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"
      )}
   )
   private RenderPass velorium$open(
      CommandEncoder encoder,
      Supplier<String> label,
      GpuTextureView colour,
      Optional<?> clearColour,
      GpuTextureView depth,
      OptionalDouble clearDepth,
      Operation<RenderPass> original
   ) {
      LevelPass level = LevelPass.currentPass();
      if (level != null) {
         this.velorium$pipeline = CloudDraw.pipeline(this.velorium$fancy);
         RenderPassDescriptor descriptor = this.velorium$pipeline == null ? null : CloudDraw.descriptor(level.colour(), level.depth());
         if (descriptor != null) {
            this.velorium$opened = GeometryHold.open(encoder, descriptor);
            return this.velorium$opened;
         }
      }

      return (RenderPass)original.call(new Object[]{encoder, label, colour, clearColour, depth, clearDepth});
   }

   @Inject(method = {RENDER}, require = 1, at = {@At("RETURN")})
   private void velorium$close(int cloudHeight, CloudStatus cloudStatus, float cloudHeightOffset, int renderDistance, Vec3 cameraPos, long gameTime, float alpha, CallbackInfo callback) {
      RenderPass opened = this.velorium$opened;
      this.velorium$opened = null;
      this.velorium$pipeline = null;
      if (opened != null) {
         opened.close();
      }
   }

   @WrapOperation(
      method = {RENDER},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V"
      )}
   )
   private void velorium$pipeline(RenderPass pass, RenderPipeline pipeline, Operation<Void> original) {
      RenderPipeline ours = this.velorium$pipeline;
      original.call(new Object[]{pass, ours == null ? pipeline : ours});
   }

   @WrapOperation(
      method = {RENDER},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;drawIndexed(IIIII)V"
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
