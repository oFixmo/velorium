package dev.velorium.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderPass.RenderArea;
import com.mojang.blaze3d.systems.RenderPassDescriptor.Attachment;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.pipeline.BindGroupLayout.Builder;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanRenderPipeline;
import dev.velorium.Velorium;
import dev.velorium.mixin.access.GpuDeviceAccessor;
import dev.velorium.mixin.access.RenderPipelineAccessor;
import dev.velorium.mixin.access.VulkanDeviceAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

// 26.2 form: Blaze3D's device layer is the concrete systems class set, the
// compiled form of a pipeline is the backend object itself, and the device's
// own pipeline cache (VulkanDevice.pipelineCache) is where a compiled
// pipeline is looked up — there is no frontend wrapper and no nullable
// getter on RenderSystem, so the cache is read through an accessor.
public final class GraphicsApi {
   // 26.2: VulkanDevice's shader/pipeline caches are plain HashMaps, so
   // concurrent compiles (Velorium's warmup workers against each other or
   // the render thread) corrupt them and surface as
   // ConcurrentModificationException inside computeIfAbsent. Every device
   // compile is therefore funnelled through this one lock; the
   // VulkanDeviceGeometryMixin wraps the device's own entry points with
   // the same lock so game-initiated compiles serialise too.
   public static final Object DEVICE_COMPILE_LOCK = new Object();

   private static final boolean KEEP_ACROSS_RELOAD = Boolean.parseBoolean(System.getProperty("velorium.keepPackAcrossReload", "true"));
   private static final Map<RenderPipeline, GraphicsApi.Held> COMPILED = new ConcurrentHashMap<>();
   private static final Map<Object, RenderPipeline> DESCRIBED = new ConcurrentHashMap<>();
   private static final Map<GraphicsApi.Same, RenderPipeline> SOURCES = new ConcurrentHashMap<>();
   private static final int SODIUM_PUSH_CONSTANTS = 20;

   private GraphicsApi() {
   }

   public static void bindTexture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
      pass.bindTexture(name, view, sampler);
   }

   public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
      CompiledRenderPipeline compiled = compiledFor(pipeline);
      if (compiled != null && compiled.isValid()) {
         pass.setPipeline(pipeline);
      } else {
         throw new IllegalStateException("There is no compiled pipeline for " + pipeline.getLocation());
      }
   }

   private static int lastPurgeLoad = -1;

   @Nullable
   public static CompiledRenderPipeline compile(GpuDevice device, RenderPipeline pipeline, @Nullable ShaderSource source) {
      // 26.2 has no RenderSystem pipeline-cache swap to hang the purge on;
      // the first compile of a new pack load does it instead, which is the
      // same moment by the time anything can observe the difference.
      int load = PackChain.liveLoad();
      if (load != lastPurgeLoad) {
         lastPurgeLoad = load;
         if (load != 0) {
            purge();
         }
      }

      if (source == null) {
         return compiledFor(pipeline);
      } else {
         GraphicsApi.Held held = COMPILED.get(pipeline);
         if (held != null) {
            return held.compiled();
         } else {
            CompiledRenderPipeline built;
            synchronized (DEVICE_COMPILE_LOCK) {
               built = device.precompilePipeline(pipeline, source);
            }
            if (built == null || !built.isValid()) {
               throw new IllegalStateException(
                  "The device refused to compile " + pipeline.getLocation() + "; the shader error is in the game log above"
               );
            }

            GraphicsApi.Held raced = COMPILED.putIfAbsent(pipeline, new GraphicsApi.Held(built));
            if (raced != null) {
               closeCompiled(pipeline, built);
               return raced.compiled();
            } else {
               describe(pipeline, built);
               return built;
            }
         }
      }
   }

   public static boolean valid(@Nullable CompiledRenderPipeline compiled) {
      return compiled != null && compiled.isValid();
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
      // On 26.2 the compiled form is the backend pipeline record itself, and
      // it carries its description as a component — no side table needed.
      if (backend instanceof VulkanRenderPipeline vulkan) {
         return vulkan.info();
      }

      return backend == null ? null : DESCRIBED.get(backend);
   }

   private static void describe(RenderPipeline pipeline, @Nullable CompiledRenderPipeline compiled) {
      if (compiled != null) {
         DESCRIBED.put(compiled, pipeline);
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
      return ours != null ? ours : gameCompiled(pipeline);
   }

   // The game's compiled form of a pipeline, read out of the Vulkan device's
   // own cache; null when the game has not compiled it. On 26.2 there is one
   // device and one cache.
   @Nullable
   private static CompiledRenderPipeline gameCompiled(RenderPipeline pipeline) {
      GpuDevice device = RenderSystem.tryGetDevice();
      if (device == null) {
         return null;
      } else if (((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice vulkan) {
         return ((VulkanDeviceAccessor)vulkan).velorium$pipelineCache().get(pipeline);
      } else {
         return null;
      }
   }

   private static void closeCompiled(@Nullable RenderPipeline pipeline, @Nullable CompiledRenderPipeline compiled) {
      if (compiled != null) {
         if (pipeline != null) {
            evictGameCompiled(pipeline, compiled);
         }

         if (compiled instanceof VulkanRenderPipeline vulkan) {
            vulkan.destroy();
         }
      }
   }

   private static void evictGameCompiled(RenderPipeline pipeline, CompiledRenderPipeline compiled) {
      GpuDevice device = RenderSystem.tryGetDevice();
      if (device != null && ((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice vulkan) {
         Map<RenderPipeline, VulkanRenderPipeline> cache = ((VulkanDeviceAccessor)vulkan).velorium$pipelineCache();
         if (cache.get(pipeline) == compiled) {
            cache.remove(pipeline);
         }
      }
   }

   private static void undescribe(@Nullable CompiledRenderPipeline compiled) {
      if (compiled != null) {
         DESCRIBED.remove(compiled);
         SOURCES.remove(new GraphicsApi.Same(compiled));
      }
   }

   static void forgetCompiled(RenderPipeline pipeline, CompiledRenderPipeline compiled) {
      GraphicsApi.Held held = COMPILED.get(pipeline);
      if (held != null && held.compiled() == compiled) {
         forget(pipeline);
      } else {
         undescribe(compiled);
         closeCompiled(pipeline, compiled);
      }
   }

   public static void forget(RenderPipeline pipeline) {
      GraphicsApi.Held held = COMPILED.remove(pipeline);
      if (held != null && held.compiled() != null) {
         undescribe(held.compiled());
         closeCompiled(pipeline, held.compiled());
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
            closeCompiled(entry.getKey(), compiled);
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
      return (id, type) -> shaders.apply(id, type);
   }

   @Nullable
   public static String shaderText(ShaderSource source, Identifier id, ShaderType type) {
      return source.get(id, type);
   }

   // On 26.2 a sampler is declared in the layout's sampler list; the uniform
   // list holds buffers alone (UniformType has no combined-image-sampler).
   public static BindGroupLayout samplers(String... names) {
      Builder builder = BindGroupLayout.builder();

      for (String name : names) {
         builder.withSampler(name);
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
      return builder.withSampler(name);
   }

   public static Identifier vertexShader(RenderPipeline pipeline) {
      return pipeline.getVertexShader();
   }

   public static Identifier fragmentShader(RenderPipeline pipeline) {
      return pipeline.getFragmentShader();
   }

   public static ColorTargetState colorTarget(RenderPipeline pipeline) {
      ColorTargetState[] states = pipeline.getColorTargetStates();
      return states.length == 0 ? null : states[0];
   }

   public static List<ColorTargetState> colorTargets(RenderPipeline pipeline) {
      return Arrays.asList(pipeline.getColorTargetStates());
   }

   public static TextureTarget textureTarget(@Nullable String label, int width, int height, boolean depth, GpuFormat colour) {
      return new TextureTarget(label, width, height, depth, colour);
   }

   public static boolean hasDepth(RenderTarget target) {
      return target.useDepth;
   }

   @Nullable
   public static RenderArea renderArea(RenderPassDescriptor descriptor) {
      return descriptor.renderArea;
   }

   public static RenderPassDescriptor withDepthAttachment(RenderPassDescriptor descriptor, GpuTextureView view, OptionalDouble clear) {
      RenderPassDescriptor rebuilt = RenderPassDescriptor.create(descriptor.label());
      rebuilt.colorAttachments.addAll(descriptor.colorAttachments());
      rebuilt.depthAttachment = new Attachment<>(view, clear);
      rebuilt.renderArea = descriptor.renderArea;
      return rebuilt;
   }

   @Nullable
   public static List<RenderPipeline> dropEntityPipelines(GpuDevice device) {
      List<RenderPipeline> dropped = new ArrayList<>();
      if (((GpuDeviceAccessor)device).velorium$backend() instanceof VulkanDevice vulkan) {
         Map<RenderPipeline, VulkanRenderPipeline> cache = ((VulkanDeviceAccessor)vulkan).velorium$pipelineCache();
         Iterator<Entry<RenderPipeline, VulkanRenderPipeline>> held = cache.entrySet().iterator();

         while (held.hasNext()) {
            Entry<RenderPipeline, VulkanRenderPipeline> entry = held.next();
            RenderPipeline pipeline = entry.getKey();
            if (declaresGameEntity(pipeline)) {
               VulkanRenderPipeline compiled = entry.getValue();
               held.remove();
               compiled.destroy();
               dropped.add(pipeline);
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

   // 26.2 has no push-constant size on the pipeline description: Sodium's
   // push constants reach the layout through Sodium's own pipeline mixin,
   // sized from the compiled shaders, so a clone that keeps the shaders
   // keeps the constants. Nothing to copy here.
   public static void withSodiumPushConstants(RenderPipeline.Builder builder) {
   }

   public static void copyPushConstants(RenderPipeline.Builder builder, RenderPipeline from) {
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
