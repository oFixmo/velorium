package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.render.GamePipelines;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.LevelPass;
import dev.velorium.render.WeatherDraw;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({WeatherEffectRenderer.class})
public abstract class WeatherEffectRendererMixin {
   @Unique
   @Nullable
   private RenderPipeline velorium$pipeline;
   @Unique
   @Nullable
   private RenderPass velorium$opened;

   @Inject(
      method = {"render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"},
      require = 1,
      at = {@At("HEAD")},
      cancellable = true
   )
   private void velorium$refuse(CallbackInfo callback) {
      if (!WeatherDraw.draws()) {
         callback.cancel();
      }
   }

   @ModifyVariable(
      method = {"render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"},
      require = 1,
      argsOnly = true,
      at = @At(
         value = "LOAD",
         ordinal = 0
      )
   )
   private RenderPass velorium$open(RenderPass pass, WeatherRenderState state, RenderPass handed, RenderPipeline game) {
      this.velorium$pipeline = null;
      this.velorium$opened = null;
      if (pass instanceof LevelPass level) {
         RenderPipeline asked = WeatherDraw.depth() ? GamePipelines.weatherDepthWrite() : game;
         this.velorium$pipeline = WeatherDraw.element(asked, level.colour(), level.depth());
         RenderPassDescriptor descriptor = this.velorium$pipeline == null ? null : WeatherDraw.descriptor();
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
      method = {"render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"},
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
      method = {"render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"},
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
      method = {"renderWeather"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setUniform(Ljava/lang/String;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;)V"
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
