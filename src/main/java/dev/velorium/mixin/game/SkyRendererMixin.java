package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.LevelPass;
import dev.velorium.render.SkyDraw;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
         target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V"
      )}
   )
   private void velorium$tilt(
      RenderPass pass,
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
         poseStack.rotate(Axis.ZP.rotationDegrees(tilt));
      }
   }

   @WrapOperation(
      method = {"render"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"
      )}
   )
   private RenderPass velorium$skyPass(
      CommandEncoder encoder,
      Supplier<String> label,
      GpuTextureView colour,
      Optional<?> clearColour,
      @Nullable GpuTextureView depth,
      OptionalDouble clearDepth,
      Operation<RenderPass> original
   ) {
      RenderPass first = (RenderPass)original.call(new Object[]{encoder, label, colour, clearColour, depth, clearDepth});
      return !SkyDraw.serves()
         ? first
         : LevelPass.open(
            first, colour, depth, () -> (RenderPass)original.call(new Object[]{encoder, label, colour, Optional.empty(), depth, OptionalDouble.empty()})
         );
   }

   @Inject(
      method = {"renderSun"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 1
   )
   private void velorium$sun(RenderPass pass, float rainBrightness, PoseStack poseStack, CallbackInfo callback) {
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
   private void velorium$moon(RenderPass pass, MoonPhase moonPhase, float rainBrightness, PoseStack poseStack, CallbackInfo callback) {
      if (!SkyDraw.draws("Sky moon")) {
         callback.cancel();
      }
   }

   @WrapOperation(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderSun", "renderMoon", "renderEndFlash"},
      require = 7,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/DynamicGpuData;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Vector4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
      )}
   )
   private GpuBufferSlice velorium$transform(DynamicGpuData uniforms, Matrix4f modelView, Vector4f colour, Operation<GpuBufferSlice> original) {
      this.velorium$modelView = modelView;
      this.velorium$colour = colour;
      return (GpuBufferSlice)original.call(new Object[]{uniforms, modelView, colour});
   }

   @WrapOperation(
      method = {"renderEndSky"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/DynamicGpuData;writeTransform(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
      )}
   )
   private GpuBufferSlice velorium$endTransform(DynamicGpuData uniforms, Matrix4f modelView, Operation<GpuBufferSlice> original) {
      this.velorium$modelView = modelView;
      this.velorium$colour = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
      return (GpuBufferSlice)original.call(new Object[]{uniforms, modelView});
   }

   @ModifyVariable(
      method = {"renderSkyDisc"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$disc(RenderPass pass) {
      return this.velorium$piece(pass, "Sky disc");
   }

   @ModifyVariable(
      method = {"renderDarkDisc"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$dark(RenderPass pass) {
      return this.velorium$piece(pass, "Sky dark");
   }

   @ModifyVariable(
      method = {"renderStars"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$stars(RenderPass pass) {
      return this.velorium$piece(pass, "Stars");
   }

   @ModifyVariable(
      method = {"renderSunriseAndSunset"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$sunrise(RenderPass pass) {
      return this.velorium$piece(pass, "Sunrise sunset");
   }

   @ModifyVariable(
      method = {"renderEndSky"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$endSky(RenderPass pass) {
      return this.velorium$piece(pass, "End sky");
   }

   @ModifyVariable(
      method = {"drawCelestialBody"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$body(RenderPass pass, Supplier<String> label) {
      String var3 = label.get();

      return this.velorium$piece(pass, switch (var3) {
         case "Sun" -> "Sky sun";
         case "Moon" -> "Sky moon";
         default -> (String)label.get();
      });
   }

   @Inject(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderEndSky", "drawCelestialBody"},
      require = 6,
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
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderEndSky", "drawCelestialBody"},
      require = 6,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setPipeline(Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;)V"
      )}
   )
   private void velorium$setPipeline(RenderPass pass, CompiledRenderPipeline compiled, Operation<Void> original) {
      RenderPipeline ours = this.velorium$pipeline;
      CompiledRenderPipeline chosen = ours == null ? null : GraphicsApi.compiledFor(ours);
      original.call(new Object[]{pass, chosen == null ? compiled : chosen});
   }

   @WrapOperation(
      method = {"renderEndSky", "drawCelestialBody"},
      require = 2,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setUniform(Ljava/lang/String;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;)V"
      )}
   )
   private void velorium$texture(RenderPass pass, String name, @Nullable GpuTextureView view, @Nullable GpuSampler sampler, Operation<Void> original) {
      original.call(new Object[]{pass, name, view, sampler});
      if (this.velorium$pipeline != null && view != null && sampler != null) {
         SkyDraw.texture(view, sampler);
      }
   }

   @WrapOperation(
      method = {"renderSkyDisc", "renderDarkDisc", "renderStars", "renderSunriseAndSunset", "renderEndSky", "drawCelestialBody"},
      require = 6,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setVertexBuffer(ILcom/mojang/renderpearl/api/buffers/GpuBufferSlice;)V"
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
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;draw(IIII)V"
      )}
   )
   private void velorium$horizon(RenderPass pass, int vertices, int instances, int firstVertex, int firstInstance, Operation<Void> original) {
      original.call(new Object[]{pass, vertices, instances, firstVertex, firstInstance});
      RenderPipeline ours = this.velorium$pipeline;
      if (ours != null) {
         SkyDraw.horizon(pass, ours);
      }
   }

   @Unique
   private RenderPass velorium$piece(RenderPass pass, String label) {
      this.velorium$pipeline = null;
      this.velorium$opened = null;
      Matrix4f modelView = this.velorium$modelView;
      Vector4f colour = this.velorium$colour;
      if (pass instanceof LevelPass level && modelView != null && colour != null) {
         RenderPipeline ours = SkyDraw.element(label, modelView, colour);
         if (ours != null && GraphicsApi.compiledFor(ours) != null) {
            RenderPassDescriptor descriptor = SkyDraw.descriptor(level.colour(), level.depth());
            if (descriptor == null) {
               return pass;
            } else {
               this.velorium$pipeline = ours;
               this.velorium$opened = GeometryHold.open(RenderSystem.getDevice().createCommandEncoder(), descriptor);
               return this.velorium$opened;
            }
         } else {
            return pass;
         }
      } else {
         return pass;
      }
   }
}
