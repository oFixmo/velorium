package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.velorium.render.GamePipelines;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.LevelPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import dev.velorium.render.WeatherDraw;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 26.2: WeatherEffectRenderer.render(Vec3, WeatherRenderState) receives no
// handed pass or pipeline; it creates its own pass on the weather target and
// picks the pipeline itself. The substitution therefore happens at the pass
// creation, with the views taken from the LevelPass currently held, exactly
// mirroring the 26.3 handed-pass flow.
@Mixin({WeatherEffectRenderer.class})
public abstract class WeatherEffectRendererMixin {
   @Unique
   @Nullable
   private RenderPipeline velorium$pipeline;
   @Unique
   @Nullable
   private RenderPass velorium$opened;

   @Inject(
      method = {"render(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V"},
      require = 1,
      at = {@At("HEAD")},
      cancellable = true
   )
   private void velorium$refuse(Vec3 cameraPos, WeatherRenderState state, CallbackInfo callback) {
      if (!WeatherDraw.draws()) {
         callback.cancel();
      }
   }

   @WrapOperation(
      method = {"render(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"
      )}
   )
   private RenderPass velorium$open(
      CommandEncoder encoder,
      java.util.function.Supplier<String> label,
      GpuTextureView colour,
      java.util.Optional<org.joml.Vector4fc> clearColour,
      GpuTextureView depth,
      java.util.OptionalDouble clearDepth,
      Operation<RenderPass> original
   ) {
      this.velorium$pipeline = null;
      this.velorium$opened = null;
      LevelPass level = LevelPass.currentPass();
      if (level != null && WeatherDraw.draws()) {
         RenderPipeline asked = WeatherDraw.depth() ? GamePipelines.weatherDepthWrite() : GamePipelines.weather();
         this.velorium$pipeline = WeatherDraw.element(asked, level.colour(), level.depth());
         RenderPassDescriptor descriptor = this.velorium$pipeline == null ? null : WeatherDraw.descriptor();
         if (descriptor != null) {
            this.velorium$opened = GeometryHold.open(encoder, descriptor);
            return this.velorium$opened;
         }
      }

      return (RenderPass)original.call(new Object[]{encoder, label, colour, clearColour, depth, clearDepth});
   }

   @Inject(
      method = {"render(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V"},
      require = 1,
      at = {@At("RETURN")}
   )
   private void velorium$close(Vec3 cameraPos, WeatherRenderState state, CallbackInfo callback) {
      RenderPass opened = this.velorium$opened;
      this.velorium$opened = null;
      this.velorium$pipeline = null;
      if (opened != null) {
         opened.close();
      }
   }

   @WrapOperation(
      method = {"render(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V"},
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
      method = {"renderWeather"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/RenderPass;bindTexture(Ljava/lang/String;Lcom/mojang/blaze3d/textures/GpuTextureView;Lcom/mojang/blaze3d/textures/GpuSampler;)V"
      )}
   )
   private void velorium$texture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler, Operation<Void> original) {
      original.call(new Object[]{pass, name, view, sampler});
      RenderPipeline ours = this.velorium$pipeline;
      if (ours != null) {
         WeatherDraw.texture(view, sampler);
         WeatherDraw.bind(pass, ours);
      }
   }
}
