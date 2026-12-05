package dev.velorium.render;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.commands.RenderPass.RenderArea;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor.Attachment;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout.Builder;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline.Pending;
import com.mojang.renderpearl.api.pipeline.ShaderSource.CachedIncludeSource;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import dev.velorium.Velorium;
import dev.velorium.mixin.access.RenderPipelineAccessor;
import dev.velorium.mixin.game.PipelineCacheAccessor;
import dev.velorium.mixin.game.RenderSystemAccessor;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Map.Entry;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class GraphicsApi {
   private static final boolean KEEP_ACROSS_RELOAD = Boolean.parseBoolean(System.getProperty("velorium.keepPackAcrossReload", "true"));
   private static final Map<RenderPipeline, GraphicsApi.Held> COMPILED = new ConcurrentHashMap<>();
   private static final Map<Object, RenderPipeline> DESCRIBED = new ConcurrentHashMap<>();
   private static final Map<GraphicsApi.Same, RenderPipeline> SOURCES = new ConcurrentHashMap<>();
   private static final int SODIUM_PUSH_CONSTANTS = 20;

   private GraphicsApi() {
   }

   public static void bindTexture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
      pass.setUniform(name, view, sampler);
   }

   public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
      GraphicsApi.Held held = COMPILED.get(pipeline);
      CompiledRenderPipeline compiled = held != null ? held.compiled() : RenderSystem.getCompiledPipelineNullable(pipeline);
      if (compiled != null && !compiled.isClosed()) {
         pass.setPipeline(compiled);
      } else {
         throw new IllegalStateException("There is no compiled pipeline for " + pipeline.getLocation());
      }
   }

   @Nullable
   public static CompiledRenderPipeline compile(GpuDevice device, RenderPipeline pipeline, @Nullable ShaderSource source) {
      if (source == null) {
         return RenderSystem.getCompiledPipelineNullable(pipeline);
      } else {
         GraphicsApi.Held held = COMPILED.get(pipeline);
         if (held != null) {
            return held.compiled();
         } else {
            CompiledRenderPipeline built;
            try {
               built = ((Pending)device.compilePipeline(pipeline, source, Runnable::run).join()).finishCompile();
            } catch (CompletionException var8) {
               if (var8.getCause() instanceof RuntimeException cause) {
                  throw cause;
               }

               if (var8.getCause() instanceof Error cause) {
                  throw cause;
               }

               throw var8;
            }

            GraphicsApi.Held raced = COMPILED.putIfAbsent(pipeline, new GraphicsApi.Held(built));
            if (raced != null) {
               if (built != null) {
                  built.close();
               }

               return raced.compiled();
            } else {
               describe(pipeline, built);
               return built;
            }
         }
      }
   }

   public static boolean valid(@Nullable CompiledRenderPipeline compiled) {
      return compiled != null && !compiled.isClosed();
   }

   static boolean adopt(RenderPipeline pipeline, CompiledRenderPipeline compiled) {
      if (COMPILED.putIfAbsent(pipeline, new GraphicsApi.Held(compiled)) != null) {
         return false;
      } else {
         describe(pipeline, compiled);
         return true;
      }
   }

   @Nullable
   public static CompiledRenderPipeline held(RenderPipeline pipeline) {
      GraphicsApi.Held held = COMPILED.get(pipeline);
      return held == null ? null : held.compiled();
   }

   @Nullable
   public static RenderPipeline describing(@Nullable Object backend) {
      return backend == null ? null : DESCRIBED.get(backend);
   }

   private static void describe(RenderPipeline pipeline, @Nullable CompiledRenderPipeline compiled) {
      if (compiled instanceof FrontendRenderPipeline front) {
         DESCRIBED.put(front.backendRenderPipeline(), pipeline);
      }

      if (compiled != null) {
         SOURCES.put(new GraphicsApi.Same(compiled), pipeline);
      }
   }

   public static void noteGameCompiled(RenderPipeline pipeline, @Nullable CompiledRenderPipeline compiled) {
      if (compiled != null) {
         SOURCES.putIfAbsent(new GraphicsApi.Same(compiled), pipeline);
      }
   }

   @Nullable
   public static RenderPipeline descriptionOf(@Nullable CompiledRenderPipeline compiled) {
      return compiled == null ? null : SOURCES.get(new GraphicsApi.Same(compiled));
   }

   @Nullable
   public static CompiledRenderPipeline compiledFor(RenderPipeline pipeline) {
      CompiledRenderPipeline ours = held(pipeline);
      return ours != null ? ours : RenderSystem.getCompiledPipelineNullable(pipeline);
   }

   private static void undescribe(@Nullable CompiledRenderPipeline compiled) {
      if (compiled instanceof FrontendRenderPipeline front) {
         DESCRIBED.remove(front.backendRenderPipeline());
      }

      if (compiled != null) {
         SOURCES.remove(new GraphicsApi.Same(compiled));
      }
   }

   public static void forget(RenderPipeline pipeline) {
      GraphicsApi.Held held = COMPILED.remove(pipeline);
      if (held != null && held.compiled() != null) {
         undescribe(held.compiled());
         held.compiled().close();
      }
   }

   public static void purge() {
      int load = PackChain.liveLoad();
      String live = load == 0 ? null : "pipeline/pack/" + load + "/";
      int ofThePack = 0;
      int carried = 0;
      Iterator<Entry<RenderPipeline, GraphicsApi.Held>> held = COMPILED.entrySet().iterator();

      while (held.hasNext()) {
         Entry<RenderPipeline, GraphicsApi.Held> entry = held.next();
         boolean pack = ofAPack(entry.getKey());
         if (pack) {
            ofThePack++;
            if (KEEP_ACROSS_RELOAD && live != null && entry.getKey().getLocation().getPath().startsWith(live)) {
               carried++;
               continue;
            }
         }

         held.remove();
         CompiledRenderPipeline compiled = entry.getValue().compiled();
         if (compiled != null) {
            undescribe(compiled);
            compiled.close();
         }
      }

      SOURCES.keySet().removeIf(key -> COMPILED.values().stream().noneMatch(kept -> kept.compiled() == key.held()));
      Velorium.logger().info("Pipeline purge: {} pipelines of the pack held, {} carried over it, property=velorium.keepPackAcrossReload", ofThePack, carried);
   }

   private static boolean ofAPack(RenderPipeline pipeline) {
      Identifier location = pipeline.getLocation();
      String namespace = location.getNamespace();
      return (namespace.equals("velorium") || namespace.startsWith("velorium_")) && location.getPath().startsWith("pipeline/pack/");
   }

   public static ShaderSource source(final BiFunction<Identifier, ShaderType, String> shaders) {
      return new ShaderSource() {
         @Nullable
         public String getShader(Identifier id, ShaderType type) {
            return shaders.apply(id, type);
         }

         @Nullable
         public CachedIncludeSource getInclude(Identifier id) {
            return null;
         }

         public void close() {
         }
      };
   }

   @Nullable
   public static String shaderText(ShaderSource source, Identifier id, ShaderType type) {
      return source.getShader(id, type);
   }

   public static BindGroupLayout samplers(String... names) {
      Builder builder = BindGroupLayout.builder();

      for (String name : names) {
         builder.withUniform(name, UniformType.COMBINED_IMAGE_SAMPLER);
      }

      return builder.build();
   }

   public static BindGroupLayout blockAndSamplers(String block, String... samplers) {
      Builder builder = BindGroupLayout.builder().withUniform(block, UniformType.UNIFORM_BUFFER);

      for (String name : samplers) {
         withSampler(builder, name);
      }

      return builder.build();
   }

   public static Builder withSampler(Builder builder, String name) {
      return builder.withUniform(name, UniformType.COMBINED_IMAGE_SAMPLER);
   }

   public static Identifier vertexShader(RenderPipeline pipeline) {
      return (Identifier)pipeline.getShaders().get(ShaderType.VERTEX);
   }

   public static Identifier fragmentShader(RenderPipeline pipeline) {
      return (Identifier)pipeline.getShaders().get(ShaderType.FRAGMENT);
   }

   public static ColorTargetState colorTarget(RenderPipeline pipeline) {
      List<ColorTargetState> states = pipeline.getColorTargetStates();
      return states.isEmpty() ? null : states.getFirst();
   }

   public static List<ColorTargetState> colorTargets(RenderPipeline pipeline) {
      return pipeline.getColorTargetStates();
   }

   public static TextureTarget textureTarget(@Nullable String label, int width, int height, boolean depth, GpuFormat colour) {
      return new TextureTarget(label, width, height, colour, depth ? GpuFormat.D32_FLOAT : null);
   }

   public static boolean hasDepth(RenderTarget target) {
      return target.hasDepth();
   }

   @Nullable
   public static RenderArea renderArea(RenderPassDescriptor descriptor) {
      return descriptor.renderArea();
   }

   public static RenderPassDescriptor withDepthAttachment(RenderPassDescriptor descriptor, GpuTextureView view, OptionalDouble clear) {
      return new RenderPassDescriptor(descriptor.label(), descriptor.colorAttachments(), new Attachment(view, clear), descriptor.renderArea());
   }

   @Nullable
   public static List<RenderPipeline> dropEntityPipelines(GpuDevice device) {
      List<RenderPipeline> dropped = new ArrayList<>();

      for (PipelineCache cache : new PipelineCache[]{RenderSystemAccessor.velorium$current(), RenderSystemAccessor.velorium$fallback()}) {
         if (cache != null) {
            Iterator<Entry<RenderPipeline, CompiledRenderPipeline>> held = ((PipelineCacheAccessor)cache).velorium$cache().entrySet().iterator();

            while (held.hasNext()) {
               Entry<RenderPipeline, CompiledRenderPipeline> entry = held.next();
               RenderPipeline pipeline = entry.getKey();
               if (declaresGameEntity(pipeline)) {
                  CompiledRenderPipeline compiled = entry.getValue();
                  held.remove();
                  compiled.close();
                  dropped.add(pipeline);
               }
            }
         }
      }

      return dropped;
   }

   private static boolean declaresGameEntity(RenderPipeline pipeline) {
      if (EntityMesh.movingBlock(pipeline)) {
         return true;
      } else {
         for (VertexFormat format : ((RenderPipelineAccessor)pipeline).velorium$declaredFormats()) {
            boolean entity = format == DefaultVertexFormat.ENTITY;
            if (entity) {
               return true;
            }
         }

         return false;
      }
   }

   public static void suspendLevelPass() {
      LevelPass.suspendCurrent();
   }

   public static void withSodiumPushConstants(com.mojang.renderpearl.api.pipeline.RenderPipeline.Builder builder) {
      builder.withPushConstantSize(20);
   }

   public static void copyPushConstants(com.mojang.renderpearl.api.pipeline.RenderPipeline.Builder builder, RenderPipeline from) {
      builder.withPushConstantSize(from.pushConstantSize());
   }

   private record Held(@Nullable CompiledRenderPipeline compiled) {
   }

   private record Same(Object held) {
      @Override
      public boolean equals(Object other) {
         return other instanceof GraphicsApi.Same same && same.held == this.held;
      }

      @Override
      public int hashCode() {
         return System.identityHashCode(this.held);
      }
   }
}
