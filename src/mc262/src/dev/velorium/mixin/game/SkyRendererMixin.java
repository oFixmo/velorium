package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.SkyDraw;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2 form: the sky pieces are handed no pass here — each writes its
// transform, then creates its own pass on the sky target through the
// command encoder. So the piece substitution happens at that creation
// call (the label names the piece, as SkyDraw expects), the transform
// writes go through DynamicUniforms (not 26.3's DynamicGpuData), and
// PoseStack rotations are mulPose. There is no whole-sky render() to wrap
// in a LevelPass; the encoder hook already suspends the level pass at
// every pass creation.
@Mixin({SkyRenderer.class})
public abstract class SkyRendererMixin {
   @Unique
   @Nullable
   private Matrix4f velorium$modelView;
   @Unique
   @Nullable
   private Vector4f velorium$colour;
   @Unique
   @Nullable
   private RenderPipeline velorium$pipeline;
   @Unique
   @Nullable
   private RenderPass velorium$opened;

   @Inject(
      method = {"renderSunMoonAndStars"},
      at = {@At(
         value = "INVOKE",
         ordinal = 0,
         shift = Shift.AFTER,
         target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionfc;)V"
      )}
   )
   private void velorium$tilt(
      PoseStack poseStack,
      float sunAngle,
      float moonAngle,
      float starAngle,
      MoonPhase moonPhase,
      float rainBrightness,
      float starBrightness,
      CallbackInfo callback
   ) {
      float tilt = SkyDraw.sunPathRotation();
      if (tilt != 0.0F) {
         poseStack.mulPose(Axis.ZP.rotationDegrees(tilt));
      }
   }

   @Inject(
      method = {"renderSun"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$sun(float rainBrightness, PoseStack poseStack, CallbackInfo callback) {
      if (!SkyDraw.draws("Sky sun")) {
         callback.cancel();
      }
   }

   @Inject(
      method = {"renderMoon"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$moon(MoonPhase moonPhase, float rainBrightness, PoseStack poseStack, CallbackInfo callback) {
      if (!SkyDraw.draws("Sky moon")) {
         callback.cancel();
      }
   }

   @WrapOperation(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderEndFlash"},
      require = 7,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/DynamicUniforms;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Vector4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"
      )}
   )
   private GpuBufferSlice velorium$transform(DynamicUniforms uniforms, Matrix4f modelView, Vector4f colour, Operation<GpuBufferSlice> original) {
      this.velorium$modelView = modelView;
      this.velorium$colour = colour;
      return (GpuBufferSlice)original.call(new Object[]{uniforms, modelView, colour});
   }

   @WrapOperation(
      method = {"renderEndSky"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/DynamicUniforms;writeTransform(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"
      )}
   )
   private GpuBufferSlice velorium$endTransform(DynamicUniforms uniforms, Matrix4f modelView, Operation<GpuBufferSlice> original) {
      this.velorium$modelView = modelView;
      this.velorium$colour = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
      return (GpuBufferSlice)original.call(new Object[]{uniforms, modelView});
   }

   @WrapOperation(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderEndSky"},
      require = 7,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"
      )}
   )
   private RenderPass velorium$piece(
      CommandEncoder encoder,
      Supplier<String> label,
      GpuTextureView colour,
      Optional<?> clearColour,
      @Nullable GpuTextureView depth,
      OptionalDouble clearDepth,
      Operation<RenderPass> original
   ) {
      this.velorium$pipeline = null;
      this.velorium$opened = null;
      Matrix4f modelView = this.velorium$modelView;
      Vector4f colourTaken = this.velorium$colour;
      if (SkyDraw.serves() && modelView != null && colourTaken != null) {
         RenderPipeline ours = SkyDraw.element(label.get(), modelView, colourTaken);
         if (ours != null && GraphicsApi.compiledFor(ours) != null) {
            RenderPassDescriptor descriptor = SkyDraw.descriptor(colour, depth);
            if (descriptor != null) {
               this.velorium$pipeline = ours;
               this.velorium$opened = GeometryHold.open(encoder, descriptor);
               return this.velorium$opened;
            }
         }
      }

      return (RenderPass)original.call(new Object[]{encoder, label, colour, clearColour, depth, clearDepth});
   }

   @Inject(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderEndSky"},
      require = 7,
      at = {@At("RETURN")}
   )
   private void velorium$done(CallbackInfo callback) {
      RenderPass opened = this.velorium$opened;
      this.velorium$opened = null;
      this.velorium$pipeline = null;
      if (opened != null) {
         opened.close();
      }
   }

   @WrapOperation(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderEndSky", "renderEndFlash"},
      require = 8,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V"
      )}
   )
   private void velorium$setPipeline(RenderPass pass, RenderPipeline game, Operation<Void> original) {
      RenderPipeline ours = this.velorium$pipeline;
      original.call(new Object[]{pass, ours == null ? game : ours});
   }

   @WrapOperation(
      method = {"renderEndSky", "renderSun", "renderMoon", "renderEndFlash"},
      require = 4,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;bindTexture(Ljava/lang/String;Lcom/mojang/blaze3d/textures/GpuTextureView;Lcom/mojang/blaze3d/textures/GpuSampler;)V"
      )}
   )
   private void velorium$texture(RenderPass pass, String name, @Nullable GpuTextureView view, @Nullable GpuSampler sampler, Operation<Void> original) {
      original.call(new Object[]{pass, name, view, sampler});
      if (this.velorium$pipeline != null && view != null && sampler != null) {
         SkyDraw.texture(view, sampler);
      }
   }

   @WrapOperation(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderEndSky", "renderEndFlash"},
      require = 8,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;setVertexBuffer(ILcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"
      )}
   )
   private void velorium$bind(RenderPass pass, int slot, GpuBufferSlice buffer, Operation<Void> original) {
      original.call(new Object[]{pass, slot, buffer});
      RenderPipeline ours = this.velorium$pipeline;
      if (ours != null) {
         SkyDraw.bind(pass, ours);
      }
   }

   @WrapOperation(
      method = {"renderSkyDisc"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;draw(IIII)V"
      )}
   )
   private void velorium$horizon(RenderPass pass, int firstVertex, int vertexCount, int firstInstance, int instanceCount, Operation<Void> original) {
      original.call(new Object[]{pass, firstVertex, vertexCount, firstInstance, instanceCount});
      RenderPipeline ours = this.velorium$pipeline;
      if (ours != null) {
         SkyDraw.horizon(pass, ours);
      }
   }
}
