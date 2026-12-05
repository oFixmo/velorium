package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline.Pending;
import java.util.concurrent.CompletionException;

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
      try {
         compiled = ((Pending)this.device.compilePipeline(pipeline, source, Runnable::run).join()).finishCompile();
      } catch (CompletionException var6) {
         Throwable cause = (Throwable)(var6.getCause() == null ? var6 : var6.getCause());
         throw new AheadCompiler.Refused(String.valueOf(cause.getMessage()));
      }

      if (compiled == null) {
         throw new AheadCompiler.Refused("the device refused it, as the line above says");
      } else {
         return new AheadCompiler.Ahead(compiled);
      }
   }

   @Override
   public void close() {
   }

   public static final class Ahead {
      private final CompiledRenderPipeline built;

      private Ahead(CompiledRenderPipeline built) {
         this.built = built;
      }

      public boolean adopt(GpuDevice device, RenderPipeline pipeline) {
         return GraphicsApi.adopt(pipeline, this.built);
      }

      public void destroy() {
         this.built.close();
      }
   }

   public static final class Refused extends Exception {
      Refused(String message) {
         super(message);
      }
   }
}
