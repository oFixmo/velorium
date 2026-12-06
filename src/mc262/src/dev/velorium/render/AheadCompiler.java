package dev.velorium.render;

import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.systems.GpuDevice;

// 26.2 form: compilation is synchronous — precompilePipeline returns the
// compiled pipeline at once, and a shader the device cannot build comes
// back invalid rather than throwing, which is this class's Refused.
public final class AheadCompiler implements AutoCloseable {
   private final GpuDevice device;

   private AheadCompiler(GpuDevice device) {
      this.device = device;
   }

   public static boolean available(GpuDevice device) {
      return true;
   }

   public static AheadCompiler open(GpuDevice device) {
      return new AheadCompiler(device);
   }

   public AheadCompiler.Ahead build(RenderPipeline pipeline, ShaderSource source) throws AheadCompiler.Refused {
      CompiledRenderPipeline compiled;
      synchronized (GraphicsApi.DEVICE_COMPILE_LOCK) {
         compiled = this.device.precompilePipeline(pipeline, source);
      }
      if (compiled == null || !compiled.isValid()) {
         throw new AheadCompiler.Refused("the device refused it; the shader error is in the game log above");
      } else {
         return new AheadCompiler.Ahead(pipeline, compiled);
      }
   }

   @Override
   public void close() {
   }

   public static final class Ahead {
      private final RenderPipeline pipeline;
      private final CompiledRenderPipeline built;

      private Ahead(RenderPipeline pipeline, CompiledRenderPipeline built) {
         this.pipeline = pipeline;
         this.built = built;
      }

      public boolean adopt(GpuDevice device, RenderPipeline pipeline) {
         return GraphicsApi.adopt(pipeline, this.built);
      }

      public void destroy() {
         GraphicsApi.forgetCompiled(this.pipeline, this.built);
      }
   }

   public static final class Refused extends Exception {
      Refused(String message) {
         super(message);
      }
   }
}
