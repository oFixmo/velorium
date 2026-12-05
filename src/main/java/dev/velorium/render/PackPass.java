package dev.velorium.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPass.RenderArea;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout.Builder;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.TranslatedUnit;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.model.TextureStage;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.SamplerPlan;
import dev.velorium.pack.target.TargetSchedule;
import dev.velorium.pack.texture.CustomImages;
import dev.velorium.render.storage.StorageBuffers;
import dev.velorium.render.storage.StorageImages;
import dev.velorium.uniform.TextSink;
import dev.velorium.uniform.WorldState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

final class PackPass {
   private static final String UNIFORM_BLOCK = "OfGlobals";
   private static final int MAX_ATTACHMENTS = 8;
   private static final int PUSH_DESCRIPTORS = 32;
   private static final GpuFormat SCREEN_FORMAT = GpuFormat.RGBA8_UNORM;
   private static final int VERTICES = 6;
   private static final Set<Identifier> ISSUED = new LinkedHashSet<>();
   private static int issuedFor = -1;
   private final String path;
   private final TextureStage textureStage;
   private final PackProgram.Loaded loaded;
   private final ChainPlan.Pass pass;
   private final List<ChainPlan.Attachment> attachments;
   private final PackValues values;
   private final PackUniforms uniforms;
   private final List<String> samplers;
   private final List<SamplerPlan.Binding> samplerBindings;
   private final List<ColorTargets.PackSource> packSources;
   private final List<String> storage;
   private final List<PackPass.LodRead> lodReads;
   private final Set<Integer> lodTargets;
   private final TargetSchedule.Bound step;
   private final RenderPipeline pipeline;
   private final ShaderSource source;
   private final Supplier<String> label;
   private final List<String> notes = new ArrayList<>();
   private final List<GpuTextureView> attachedViews = new ArrayList<>();
   private boolean unwritableNoted;
   private final List<String> unusableViews;
   private RenderArea area;
   private int areaWidth;
   private int areaHeight;
   private final int outputs;
   private final int offset;
   private final boolean last;

   PackPass(String place, String program, PackProgram.Loaded loaded, ChainPlan.Pass pass, ColorTargets targets, PackValues values, int load, int offset) {
      this.path = place.isEmpty() ? program : place + "/" + program;
      this.textureStage = TextureStage.of(program).orElse(null);
      this.loaded = loaded;
      this.pass = pass;
      this.attachments = List.copyOf(pass.attachments());
      this.offset = offset;
      this.last = this.attachments.isEmpty();
      String label = "Velorium " + this.path;
      this.label = () -> label;
      this.values = values;
      this.uniforms = new PackUniforms(loaded.program().uniforms(), values.catalog());
      this.samplers = loaded.program().samplers().stream().map(TranslatedUnit.Uniform::name).toList();
      this.samplerBindings = this.samplers.stream().map(loaded.samplers()::binding).toList();
      this.unusableViews = StorageImages.unusableViews(this.samplers);
      if (!this.unusableViews.isEmpty()) {
         Velorium.logger().warn("{} is not drawn: it reads {} through a view this device cannot sample and store in that format", this.path, this.unusableViews);
      }

      List<ColorTargets.PackSource> sources = new ArrayList<>();

      for (int at = 0; at < this.samplers.size(); at++) {
         SamplerPlan.Binding binding = this.samplerBindings.get(at);
         String named = binding.defaulted() ? TargetName.canonical(0) : this.samplers.get(at);
         sources.add(binding.kind() == SamplerPlan.Kind.PACK_TEXTURE ? targets.packSource(this.textureStage, named) : null);
      }

      this.packSources = Collections.unmodifiableList(sources);
      this.storage = loaded.storageBlocks().stream().distinct().filter(StorageBuffers::named).toList();
      this.lodReads = lodReadsOf(program, loaded, targets);
      this.lodTargets = this.lodReads.stream().map(PackPass.LodRead::target).collect(Collectors.toSet());
      this.step = targets.schedule().step(program).orElse(null);
      if (this.attachments.size() > 8) {
         throw new IllegalStateException(this.path + " writes " + this.attachments.size() + " targets and a pipeline carries 8");
      } else {
         int declared = loaded.program().stages().get(ProgramStage.FRAGMENT).notes().fragmentOutputs();
         this.outputs = this.last ? 1 : Math.min(Math.max(this.attachments.size(), declared), 8);
         String vertex = loaded.program().stages().get(ProgramStage.VERTEX).text();
         String fragment = loaded.program().stages().get(ProgramStage.FRAGMENT).text();
         String stem = "pack/" + load + "/" + (place.isEmpty() ? "root" : place) + "/" + program;
         Identifier vertexId = Identifier.fromNamespaceAndPath("velorium", stem + "/vertex");
         Identifier fragmentId = Identifier.fromNamespaceAndPath("velorium", stem + "/fragment");
         claim(load, this.path, vertexId, fragmentId);
         this.source = GraphicsApi.source((id, type) -> {
            if (type == ShaderType.FRAGMENT) {
               return fragmentId.equals(id) ? fragment : null;
            } else {
               return vertexId.equals(id) ? vertex : null;
            }
         });
         Builder bindings = BindGroupLayout.builder().withUniform("OfGlobals", UniformType.UNIFORM_BUFFER);
         this.samplers.forEach(name -> GraphicsApi.withSampler(bindings, name));
         this.storage.forEach(name -> bindings.withUniform(name, UniformType.UNIFORM_BUFFER));
         com.mojang.renderpearl.api.pipeline.RenderPipeline.Builder builder = RenderPipeline.builder(new Snippet[0])
            .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/" + stem))
            .withVertexShader(vertexId)
            .withFragmentShader(fragmentId)
            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(bindings.build())
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withCull(false);
         if (this.last) {
            builder.withColorTargetState(0, new ColorTargetState(Optional.empty(), SCREEN_FORMAT, 7));
         } else {
            for (int slot = 0; slot < this.attachments.size(); slot++) {
               int index = this.attachments.get(slot).target();
               GpuFormat format = targets.format(index);
               if (format == null) {
                  throw new IllegalStateException(this.path + " writes " + TargetName.canonical(index) + " and the plan carries no format for it");
               }

               builder.withColorTargetState(slot, new ColorTargetState(BlendFunctions.of(targets.blend(program), Optional.empty()), format, 15));
            }

            for (int slot = this.attachments.size(); slot < this.outputs; slot++) {
               builder.withUnusedColorTargetState(slot);
            }
         }

         this.pipeline = builder.build();
         ShadowCompare.note(this.pipeline, this.path, loaded);
         if (!GeometryStage.note(this.pipeline, this.path, loaded)) {
            this.notes
               .add(
                  this.path
                     + " ships a geometry stage and this device cannot run one, so the pass is drawn without whatever that stage worked out per primitive"
               );
         }

         this.noteGaps(declared);
      }
   }

   CompiledRenderPipeline compile(GpuDevice device) {
      return GraphicsApi.compile(device, this.pipeline, this.source);
   }

   String path() {
      return this.path;
   }

   TargetSchedule.Bound step() {
      return this.step;
   }

   String program() {
      return this.pass.program();
   }

   int uniformOffset() {
      return this.offset;
   }

   List<PackPass.LodRead> lodReads() {
      return this.lodReads;
   }

   List<ChainPlan.Attachment> attachments() {
      return this.attachments;
   }

   boolean readsCenterDepth() {
      return this.samplers.contains(SamplerPlan.centerDepth());
   }

   private static List<PackPass.LodRead> lodReadsOf(String program, PackProgram.Loaded loaded, ColorTargets targets) {
      Set<Integer> asked = targets.lodReads(program);
      if (asked.isEmpty() && targets.mipmapped().isEmpty()) {
         return List.of();
      } else {
         Map<Integer, TargetSchedule.Side> reads = new LinkedHashMap<>();

         for (TranslatedUnit.Uniform uniform : loaded.program().samplers()) {
            SamplerPlan.Binding binding = loaded.samplers().binding(uniform.name());
            if (binding.kind() == SamplerPlan.Kind.COLORTEX && (asked.contains(binding.index()) || targets.isMipmapped(binding.index()))) {
               reads.putIfAbsent(binding.index(), binding.side());
            }
         }

         return reads.entrySet().stream().map(entry -> new PackPass.LodRead(entry.getKey(), entry.getValue())).toList();
      }
   }

   int uniformSize() {
      return Math.max(16, this.uniforms.size());
   }

   static int uniformSizeOf(PackProgram.Loaded loaded) {
      return Math.max(16, new PackUniforms(loaded.program().uniforms()).size());
   }

   void write(Std140Builder into, WorldState world) {
      this.uniforms.write(into, world);
   }

   String decoded(WorldState world) {
      TextSink sink = new TextSink();
      this.uniforms.write(sink, world);
      return sink.text();
   }

   int descriptors() {
      return this.samplers.size() + 2;
   }

   String describe() {
      StringBuilder line = new StringBuilder(this.path).append(" writes ").append(this.writes());
      if (!this.last && !this.pass.size().full()) {
         line.append(", sized ")
            .append(
               this.pass.size().relative()
                  ? String.format(Locale.ROOT, "%.3f by %.3f of the screen", this.pass.size().width(), this.pass.size().height())
                  : (int)this.pass.size().width() + " by " + (int)this.pass.size().height() + " pixels"
            );
      }

      line.append(", ")
         .append(this.loaded.program().uniforms().size())
         .append(" uniforms and ")
         .append(this.samplers.size())
         .append(" samplers, ")
         .append(this.descriptors())
         .append(" descriptors");
      List<String> defaulted = this.loaded.samplers().defaulted();
      if (!defaulted.isEmpty()) {
         line.append(", ").append(TargetName.canonical(0)).append(" by default for ").append(String.join(", ", defaulted));
      }

      return line.toString();
   }

   private String writes() {
      return this.last
         ? "the game's own target"
         : this.attachments
            .stream()
            .map(attachment -> TargetName.canonical(attachment.target()) + " " + attachment.side().name().toLowerCase(Locale.ROOT))
            .collect(Collectors.joining(", "));
   }

   List<String> notes() {
      return List.copyOf(this.notes);
   }

   static Set<Integer> colourImages(PackProgram.Loaded loaded) {
      Set<Integer> indices = new LinkedHashSet<>();

      for (TranslatedUnit.Uniform sampler : loaded.program().samplers()) {
         TargetName.imageIndex(sampler.name()).ifPresent(indices::add);
      }

      return indices;
   }

   static String describe(List<TranslatedUnit.Uniform> samplers) {
      return samplers.stream().map(sampler -> sampler.name() + " as " + sampler.type()).collect(Collectors.joining(", "));
   }

   void draw(
      CommandEncoder encoder,
      ColorTargets targets,
      GpuTextureView depthView,
      GpuTextureView distantView,
      GpuBuffer quad,
      GpuBufferSlice uniforms,
      int screenWidth,
      int screenHeight
   ) {
      if (this.last) {
         throw new IllegalStateException(this.path + " writes the game's target and has to be drawn through drawFinal");
      } else {
         this.attachedViews.clear();

         for (ChainPlan.Attachment attachment : this.attachments) {
            this.attachedViews.add(this.view(targets, attachment));

         }

         PassDescriptor descriptor = PassDescriptor.create(this.label);

         for (GpuTextureView view : this.attachedViews) {
            descriptor.withColorAttachment(view, targets.takeClear(view));
         }

         for (int slot = this.attachments.size(); slot < this.outputs; slot++) {
            descriptor.withUnusedColorAttachment();
         }

         descriptor.withRenderArea(this.area(screenWidth, screenHeight));
         if (targets.hasPendingClears()) {
            targets.flushPending(encoder);
         }

         RenderPass pass = encoder.createRenderPass(descriptor.build());

         try {
            this.record(pass, targets, depthView, distantView, quad, uniforms);
         } catch (Throwable var14) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var13) {
                  var14.addSuppressed(var13);
               }
            }

            throw var14;
         }

         if (pass != null) {
            pass.close();
         }
      }
   }

   private RenderArea area(int screenWidth, int screenHeight) {
      if (this.area == null || screenWidth != this.areaWidth || screenHeight != this.areaHeight) {
         this.areaWidth = screenWidth;
         this.areaHeight = screenHeight;
         this.area = new RenderArea(0, 0, this.pass.size().width(screenWidth), this.pass.size().height(screenHeight));
      }

      return this.area;
   }

   void drawFinal(
      CommandEncoder encoder,
      GpuTextureView into,
      ColorTargets targets,
      GpuTextureView depthView,
      GpuTextureView distantView,
      GpuBuffer quad,
      GpuBufferSlice uniforms
   ) {
      if (!this.last) {
         throw new IllegalStateException(
            this.path + " writes " + this.attachments.size() + " colour targets of the pack and cannot be drawn onto the game's own"
         );
      } else {
         RenderPass pass = encoder.createRenderPass(this.label, into, Optional.empty());

         try {
            this.record(pass, targets, depthView, distantView, quad, uniforms);
         } catch (Throwable var12) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var11) {
                  var12.addSuppressed(var11);
               }
            }

            throw var12;
         }

         if (pass != null) {
            pass.close();
         }
      }
   }

   private void record(RenderPass pass, ColorTargets targets, GpuTextureView depthView, GpuTextureView distantView, GpuBuffer quad, GpuBufferSlice uniforms) {
      GraphicsApi.setPipeline(pass, this.pipeline);
      RenderSystem.bindDefaultUniforms(pass);
      pass.setUniform("OfGlobals", uniforms);
      StorageBuffers.bind(pass, this.storage);
      pass.setVertexBuffer(0, quad.slice());
      if (this.unusableViews.isEmpty() && this.bindSamplers(pass, targets, depthView, distantView)) {
         pass.draw(6, 1, 0, 0);
      }
   }

   private boolean bindSamplers(RenderPass pass, ColorTargets targets, GpuTextureView depthView, GpuTextureView distantView) {
      for (int at = 0; at < this.samplers.size(); at++) {
         String sampler = this.samplers.get(at);
         SamplerPlan.Binding binding = this.samplerBindings.get(at);
         OptionalInt image = TargetName.imageIndex(sampler);
         if (image.isPresent()) {
            int index = image.getAsInt();
            TargetSchedule.Side side = this.step == null
               ? (targets.schedule().flippedAtEnd().contains(index) ? TargetSchedule.Side.ALT : TargetSchedule.Side.MAIN)
               : this.step.read(index);
            TargetSurface target = targets.surface(index, side);
            if (target == null || !target.storage()) {
               if (!this.unwritableNoted) {
                  this.unwritableNoted = true;
                  Velorium.logger()
                     .warn(
                        "{} stores into {}, which {}, so it is not drawn",
                        new Object[]{
                           this.path,
                           sampler,
                           target == null ? "this place never allocated" : "was not created writable: this device makes no storage image of its format"
                        }
                     );
               }

               return false;
            }

            GraphicsApi.bindTexture(pass, sampler, target.storageView(), sampler(false, FilterMode.NEAREST, false));
         } else {
            ColorTargets.PackSource source = this.packSources.get(at);
            GpuTextureView supplied = source == null ? null : targets.packView(source.image());
            TargetSurface surface = binding.kind() == SamplerPlan.Kind.COLORTEX ? targets.surface(binding.index(), binding.side()) : null;

            GpuTextureView var10000;
            if (supplied != null) {
               var10000 = supplied;
            } else {
               switch (binding.kind()) {
                  case COLORTEX:
                     var10000 = surface == null ? null : surface.view();
                     break;
                  case DEPTH:
                     var10000 = depth(binding.sampler(), targets, depthView);
                     break;
                  case SHADOW_DEPTH:
                     var10000 = or(
                        this.loaded.samplers().withoutTranslucents(binding.sampler()) ? targets.shadow().depthWithoutTranslucents() : targets.shadow().depth(),
                        or(ConstantTextures.farPlaneIfReady(), targets.white())
                     );
                     break;
                  case SHADOW_COLOUR:
                     var10000 = or(targets.shadow().colour(binding.index()), targets.white());
                     break;
                  case NOISE:
                     var10000 = targets.noise();
                     break;
                  case CENTER_DEPTH:
                     var10000 = centerDepth(targets);
                     break;
                  case DISTANT_DEPTH:
                     var10000 = distant(binding.sampler(), targets, distantView);
                     break;
                  case UNSERVED:
                  case UNBINDABLE:
                  case PACK_TEXTURE:
                  case CUSTOM_IMAGE:
                  case COLOUR_IMAGE:
                     var10000 = targets.black();
                     break;
                  default:
                     throw new MatchException(null, null);
               }
            }

            GpuTextureView bound = var10000;
            FilterMode var18;
            if (supplied != null) {
               var18 = source.filter();
            } else {
               switch (binding.kind()) {
                  case COLORTEX:
                     var18 = targets.filter(binding.index());
                     break;
                  case DEPTH:
                  case CENTER_DEPTH:
                  case DISTANT_DEPTH:
                  case UNSERVED:
                  case UNBINDABLE:
                  case PACK_TEXTURE:
                  default:
                     var18 = FilterMode.NEAREST;
                     break;
                  case SHADOW_DEPTH:
                     var18 = targets.shadow().depthFilter(this.loaded.samplers().withoutTranslucents(binding.sampler()));
                     break;
                  case SHADOW_COLOUR:
                  case NOISE:
                     var18 = FilterMode.LINEAR;
                     break;
                  case CUSTOM_IMAGE:
                     var18 = customImageFilter(sampler);
               }
            }

            FilterMode filter = var18;

            boolean mipmaps = switch (binding.kind()) {
               case COLORTEX -> surface != null
                  && surface.chainWritten()
                  && (this.lodTargets.contains(binding.index()) || targets.isMipmapped(binding.index()));
               default -> false;
               case SHADOW_DEPTH -> targets.shadow().depthMipmapped(this.loaded.samplers().withoutTranslucents(binding.sampler()));
               case SHADOW_COLOUR -> targets.shadow().colourMipmapped(binding.index());
            };
            GraphicsApi.bindTexture(
               pass,
               sampler,
               bound == null ? targets.black() : bound,
               supplied != null ? sampler(source.repeat(), filter, source.mipmaps()) : sampler(binding.kind(), filter, mipmaps)
            );
         }
      }

      return true;
   }

   static GpuTextureView depth(String sampler, ColorTargets targets, GpuTextureView depthView) {
      if (SamplerPlan.depthCopy(sampler)) {
         if (SamplerPlan.preHandCopy(sampler)) {
            GpuTextureView preHand = targets.depth().preHand();
            if (preHand != null) {
               return preHand;
            }
         }

         GpuTextureView opaque = targets.depth().opaque();
         if (opaque != null) {
            return opaque;
         }
      }

      return depthView == null ? targets.white() : depthView;
   }

   static GpuTextureView distant(String sampler, ColorTargets targets, GpuTextureView distantView) {
      return SamplerPlan.distantWithoutWater(sampler) ? or(targets.depth().distantOpaque(), targets.white()) : or(distantView, targets.white());
   }

   static GpuTextureView centerDepth(ColorTargets targets) {
      return or(targets.centerDepth().view(), targets.white());
   }

   private static GpuTextureView or(GpuTextureView view, GpuTextureView fallback) {
      return view == null ? fallback : view;
   }

   static GpuSampler sampler(SamplerPlan.Kind kind, FilterMode filter, boolean mipmaps) {
      return sampler(kind == SamplerPlan.Kind.NOISE, filter, mipmaps);
   }

   static FilterMode customImageFilter(String sampler) {
      return CustomImages.viewFormat(sampler).map(GpuFormats::filterFor).orElse(FilterMode.NEAREST);
   }

   static GpuSampler sampler(boolean repeat, FilterMode filter, boolean mipmaps) {
      return repeat ? RenderSystem.getSamplerCache().getRepeat(filter, mipmaps) : RenderSystem.getSamplerCache().getClampToEdge(filter, mipmaps);
   }

   private GpuTextureView view(ColorTargets targets, ChainPlan.Attachment attachment) {
      GpuTextureView view = targets.view(attachment.target(), attachment.side());
      if (view == null) {
         throw new IllegalStateException(
            this.path + " writes " + TargetName.canonical(attachment.target()) + " on its " + attachment.side() + " half and nothing was allocated for it"
         );
      } else {
         return view;
      }
   }

   private void noteGaps(int declared) {
      if (declared > this.attachments.size() && !this.last) {
         this.notes
            .add(
               this.path
                  + " declares "
                  + declared
                  + " fragment outputs for "
                  + this.attachments.size()
                  + " draw buffers, so the ones past the last draw buffer are written nowhere"
            );
      }

      if (this.last && declared > 1) {
         this.notes
            .add(this.path + " declares " + declared + " fragment outputs and a final writes the game's one target, so all but the first are written nowhere");
      }

      if (this.descriptors() > 32) {
         this.notes.add(this.path + " binds " + this.descriptors() + " descriptors in one set, past the 32 a device commonly allows pushed at once");
      }

      PackValues.Gaps gaps = this.values.classify(this.uniforms.unsupplied());
      if (!gaps.engine().isEmpty()) {
         this.notes
            .add(this.path + " reads " + gaps.engine().size() + " values written as zeroes because this engine does not supply them yet: " + gaps.engine());
      }

      if (!gaps.pack().isEmpty()) {
         this.notes
            .add(
               this.path
                  + " reads "
                  + gaps.pack().size()
                  + " values "
                  + this.loaded.packName()
                  + " declares for itself, and none of those declarations survived: "
                  + gaps.pack()
            );
      }

      if (!gaps.nobody().isEmpty()) {
         this.notes
            .add(this.path + " reads " + gaps.nobody().size() + " values no engine answers, Iris included, so they are zeroes there too: " + gaps.nobody());
      }

      PackValues.standIns(this.loaded.program().uniforms().stream().map(TranslatedUnit.Uniform::name).toList())
         .forEach(
            (reason, names) -> this.notes
               .add(
                  this.path
                     + " reads "
                     + names
                     + " answered with a stand-in rather than with a value, which count as supplied everywhere else, because "
                     + reason
               )
         );
      List<String> unserved = this.loaded.samplers().unserved();
      if (!unserved.isEmpty()) {
         this.notes.add(this.path + " declares " + unserved.size() + " samplers that read one black pixel because nothing serves them: " + unserved);
      }

      List<TranslatedUnit.Uniform> unbindable = this.loaded.unbindable();
      if (!unbindable.isEmpty()) {
         this.notes
            .add(
               this.path + " is being drawn although it declares " + describe(unbindable) + ", which this backend cannot bind, so its pipeline will not build"
            );
      }
   }

   private static synchronized void claim(int load, String path, Identifier vertex, Identifier fragment) {
      if (issuedFor != load) {
         issuedFor = load;
         ISSUED.clear();
      }

      if (!ISSUED.add(vertex) || !ISSUED.add(fragment)) {
         throw new IllegalStateException(
            "Two programs of one load would be compiled under the same names, " + vertex + " and " + fragment + ", the second being " + path
         );
      }
   }

   record LodRead(int target, TargetSchedule.Side side) {
   }
}


