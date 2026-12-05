package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.TranslatedUnit;
import dev.velorium.glsl.VertexInputs;
import dev.velorium.pack.model.AlphaTest;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.model.RenderStage;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.model.TargetSize;
import dev.velorium.pack.option.OptionValue;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer.ExecuteInfo;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.PreparedRenderType.Texture;
import org.joml.Matrix4fc;

public final class EntityDraw extends FamilyDraw {
   private static volatile boolean wanted;
   private static volatile boolean opaqueFeatures;
   private static volatile boolean translucentFeatures;
   private static volatile boolean shadowFeatures;
   private static final String LABEL = "Velorium entity";
   private static final String TEXTURE = "Sampler0";
   private static final String ENTITIES = "gbuffers_entities";
   private static final String BLOCK = "gbuffers_block";
   private static final String TERRAIN_SOLID = "gbuffers_terrain_solid";
   private static final String TERRAIN_CUTOUT = "gbuffers_terrain_cutout";
   private static final String ENTITIES_TRANSLUCENT = "gbuffers_entities_translucent";
   private static final String BLOCK_TRANSLUCENT = "gbuffers_block_translucent";
   private static final String DAMAGED_BLOCK = "gbuffers_damagedblock";
   private static final String LINE = "gbuffers_line";
   private static final String SPIDER_EYES = "gbuffers_spidereyes";
   private static final AlphaTest CUTOUT = AlphaTest.ONE_TENTH;
   private static final Map<RenderPipeline, VertexFormat> TEXT_FORMATS = textFormats();
   private static final Set<RenderPipeline> TEXT_INTENSITY = Set.of(
      RenderPipelines.TEXT_GRAYSCALE, RenderPipelines.TEXT_GRAYSCALE_POLYGON_OFFSET, RenderPipelines.TEXT_GRAYSCALE_SEE_THROUGH
   );
   private static final Set<RenderPipeline> PINNED = Stream.of(
         RenderPipelines.END_CRYSTAL_BEAM,
         RenderPipelines.ENTITY_CUTOUT_Z_OFFSET,
         RenderPipelines.ENERGY_SWIRL,
         GamePipelines.textBackground(),
         GamePipelines.textBackgroundSeeThrough()
      )
      .filter(Objects::nonNull)
      .collect(Collectors.toUnmodifiableSet());
   private static final Map<RenderPipeline, EntityDraw.Element> ELEMENTS = new LinkedHashMap<>();
   private static final Map<RenderPipeline, EntityDraw.Element> BLOCK_ELEMENTS;
   private static final String HAND = "gbuffers_hand";
   private static final String HAND_WATER = "gbuffers_hand_water";
   private static final Map<RenderPipeline, EntityDraw.Element> HAND_ELEMENTS;
   private static final Map<RenderPipeline, EntityDraw.Element> HAND_WATER_ELEMENTS;
   private static final String SHADOW_ENTITIES = "shadow_entities";
   private static final String SHADOW_CUTOUT = "shadow_cutout";
   private static final String SHADOW_WATER = "shadow_water";
   private static final Map<RenderPipeline, EntityDraw.Element> SHADOW_ELEMENTS;
   private static final String ARMOR_GLINT = "gbuffers_armor_glint";
   private static final EntityDraw.Element GLINT_EARLY;
   private static final EntityDraw.Element GLINT_LATE;
   private static final EntityDraw.Element GLINT_HAND;
   private static final EntityDraw.Element GLINT_HAND_WATER;
   private static final EntityDraw.Element CRUMBLING_EARLY;
   private static final EntityDraw.Element CRUMBLING_LATE;
   private static final Map<RenderPipeline, EntityDraw.Element> FIXED;
   private final PackChain owner;
   private final Path packPath;
   private final String place;
   private final Map<String, OptionValue> chosen;
   private final String profile;
   private final PackValues values;
   private final int load;
   private final ChainPlan plan;
   private final TargetPlan chainTargets;
   private final boolean chainRuns;
   private final boolean seeded;
   private final ColorTargets targets;
   private final Map<String, EntityProgram> programs = new LinkedHashMap<>();
   private EntityDraw.Element recordedElement;
   private EntityProgram recordedProgram;
   private volatile boolean read;
   private final Set<String> refused = new LinkedHashSet<>();
   private final Set<RenderPipeline> droppedPipelines = new LinkedHashSet<>();
   private RenderPass open;
   private EntityProgram drawing;
   private RenderPipeline bound;

   private static Map<RenderPipeline, VertexFormat> textFormats() {
      Map<RenderPipeline, VertexFormat> formats = new HashMap<>();
      formats.put(RenderPipelines.TEXT, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
      formats.put(RenderPipelines.TEXT_GRAYSCALE, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
      formats.put(RenderPipelines.TEXT_POLYGON_OFFSET, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
      formats.put(RenderPipelines.TEXT_GRAYSCALE_POLYGON_OFFSET, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
      formats.put(RenderPipelines.TEXT_SEE_THROUGH, DefaultVertexFormat.POSITION_TEX_COLOR);
      formats.put(RenderPipelines.TEXT_GRAYSCALE_SEE_THROUGH, DefaultVertexFormat.POSITION_TEX_COLOR);
      RenderPipeline background = GamePipelines.textBackground();
      if (background != null) {
         formats.put(background, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
      }

      RenderPipeline seeThrough = GamePipelines.textBackgroundSeeThrough();
      if (seeThrough != null) {
         formats.put(seeThrough, DefaultVertexFormat.POSITION_COLOR);
      }

      return Map.copyOf(formats);
   }

   private static EntityDraw.Element blockTwin(EntityDraw.Element mob) {
      return PINNED.contains(mob.pipeline())
         ? new EntityDraw.Element(mob.pipeline(), "block_" + mob.element(), mob.program(), mob.alphaTest(), RenderStage.BLOCK_ENTITIES, false)
         : new EntityDraw.Element(
            mob.pipeline(),
            "block_" + mob.element(),
            mob.blended() ? "gbuffers_block_translucent" : "gbuffers_block",
            CUTOUT,
            RenderStage.BLOCK_ENTITIES,
            false
         );
   }

   private static void twins(Map<RenderPipeline, EntityDraw.Element> into, String prefix, String program, RenderStage stage, boolean afterDeferred) {
      ELEMENTS.values()
         .stream()
         .map(mob -> new EntityDraw.Element(mob.pipeline(), prefix + mob.element(), program, mob.text() ? AlphaTest.NON_ZERO : CUTOUT, stage, afterDeferred))
         .forEach(element -> into.put(element.pipeline(), element));
   }

   private static void shadowTwins(Map<RenderPipeline, EntityDraw.Element> from) {
      from.values()
         .stream()
         .filter(mob -> mob.pipeline() != RenderPipelines.ENTITY_SHADOW && !mob.lines())
         .map(
            mob -> {
               if (!mob.movingBlock()) {
                  return new EntityDraw.Element(
                     mob.pipeline(), "shadow_" + mob.element(), "shadow_entities", mob.text() ? AlphaTest.NON_ZERO : CUTOUT, RenderStage.ENTITIES, false
                  );
               } else {
                  String program = RenderPipelines.TRANSLUCENT_BLOCK.equals(mob.pipeline()) ? "shadow_water" : "shadow_cutout";
                  return new EntityDraw.Element(mob.pipeline(), "shadow_" + mob.element(), program, CUTOUT, RenderStage.ENTITIES, false);
               }
            }
         )
         .forEach(element -> SHADOW_ELEMENTS.put(element.pipeline(), element));
   }

   private static void put(EntityDraw.Element element) {
      ELEMENTS.put(element.pipeline(), element);
   }

   private static EntityDraw.Element glint(String element, RenderStage stage, boolean afterDeferred) {
      return new EntityDraw.Element(RenderPipelines.GLINT, element, "gbuffers_armor_glint", AlphaTest.NON_ZERO, stage, afterDeferred);
   }

   private static EntityDraw.Element crumbling(String element, boolean afterDeferred) {
      return new EntityDraw.Element(RenderPipelines.CRUMBLING, element, "gbuffers_damagedblock", CUTOUT, RenderStage.NONE, afterDeferred, true);
   }

   private static EntityDraw.Element element(RenderPipeline pipeline) {
      if (shadowFeatures) {
         return SHADOW_ELEMENTS.get(pipeline);
      } else {
         EntityDraw.Element fixed = FIXED.get(pipeline);
         if (fixed != null) {
            return fixed;
         } else if (pipeline == RenderPipelines.CRUMBLING) {
            return translucentFeatures ? CRUMBLING_LATE : CRUMBLING_EARLY;
         } else if (HandDraw.drawing()) {
            if (pipeline == RenderPipelines.GLINT) {
               return HandDraw.drawingSolid() ? GLINT_HAND : GLINT_HAND_WATER;
            } else {
               return (HandDraw.drawingSolid() ? HAND_ELEMENTS : HAND_WATER_ELEMENTS).get(pipeline);
            }
         } else if (pipeline == RenderPipelines.GLINT) {
            return translucentFeatures ? GLINT_LATE : GLINT_EARLY;
         } else {
            return BlockEntityGeometry.drawing() ? BLOCK_ELEMENTS.get(pipeline) : ELEMENTS.get(pipeline);
         }
      }
   }

   EntityDraw(
      PackChain owner,
      Path packPath,
      String place,
      Map<String, OptionValue> chosen,
      String profile,
      PackValues values,
      int load,
      ChainPlan plan,
      TargetPlan chainTargets,
      boolean chainRuns,
      boolean seeded,
      ColorTargets targets
   ) {
      this.owner = owner;
      this.packPath = packPath;
      this.place = place;
      this.chosen = Map.copyOf(chosen);
      this.profile = profile;
      this.values = values;
      this.load = load;
      this.plan = plan;
      this.chainTargets = chainTargets;
      this.chainRuns = chainRuns;
      this.seeded = seeded;
      this.targets = targets;
   }

   static void wanted(boolean asked) {
      wanted = asked;
      EntityMesh.ask();
   }

   public static boolean wanted() {
      return wanted;
   }

   void prefetch() {
      this.prefetch(null);
   }

   @Override
   void prefetch(OpenedPack shared) {
      if (!this.read && (wanted() || HandDraw.wanted())) {
         this.read(shared);
      }
   }

   public static void opaqueFeatures(boolean drawing) {
      opaqueFeatures = drawing;
      if (!drawing) {
         closeWindow();
      }
   }

   public static void translucentFeatures(boolean drawing) {
      translucentFeatures = drawing;
      if (!drawing) {
         closeWindow();
      }
   }

   public static void shadowFeatures(boolean drawing) {
      shadowFeatures = drawing;
      if (!drawing) {
         closeWindow();
      }
   }

   private static boolean inWindow(EntityDraw.Element element) {
      if (element.shadow()) {
         return shadowFeatures;
      } else {
         return element.afterStage() ? translucentFeatures : opaqueFeatures;
      }
   }

   private static boolean onMainTarget(PreparedRenderType prepared) {
      return GameRender.drawsOnMainTarget(prepared);
   }

   private static void closeWindow() {
      BlockEntityGeometry.clear();
      EntityIdentifiers.clear();
      endGroup();
   }

   public static boolean draw(PreparedRenderType prepared, ExecuteInfo info) {
      if (served(prepared, info)) {
         return true;
      } else if (shadowFeatures) {
         EntityDraw draw = PackChain.entities();
         if (draw != null) {
            draw.dropped(prepared.pipeline());
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean served(PreparedRenderType prepared, ExecuteInfo info) {
      EntityDraw draw = PackChain.entities();
      if (draw == null) {
         return false;
      } else {
         GpuDevice device = RenderSystem.tryGetDevice();
         EntityDraw.Element element = element(prepared.pipeline());
         boolean inMoment = element != null && element.hand() ? HandDraw.wanted() : wanted && element != null && inWindow(element);
         if (!inMoment || !EntityMesh.carrying() || device == null || element == null) {
            draw.end();
            return false;
         } else if (!element.shadow() && !onMainTarget(prepared)) {
            draw.end();
            String target = GameRender.drawTargetName(prepared);
            return draw.refuse(
               element,
               "elsewhere:" + (element.glint() ? "glint" : "entity") + ":" + target,
               true,
               "the game sends it to "
                  + target
                  + ", which it composes itself afterwards, and the pack's colour targets cannot be attached beside a picture this engine has not got. It is the game's improved transparency that allocates those targets, and this engine turns that option off when the pack is loaded, as Iris does when shaders are enabled (mixin/fabulous/MixinDisableFabulousGraphics.java:37-40). Reaching this line means it was turned back on afterwards, and turning it off again gives the draw back"
            );
         } else {
            try {
               return draw.record(device, element, prepared, info);
            } catch (GpuDeviceLossException var7) {
               throw var7;
            } catch (RuntimeException var8) {
               wanted = false;
               HandDraw.stopped();
               Velorium.logger().error("Velorium stopped drawing the entities, the hand and the glint after an error", var8);
               draw.end();
               return false;
            }
         }
      }
   }

   public static void endGroup() {
      EntityDraw draw = PackChain.entities();
      if (draw != null) {
         draw.end();
      }
   }

   private boolean shown() {
      return !this.chainRuns || this.owner.drawable();
   }

   private boolean record(GpuDevice device, EntityDraw.Element element, PreparedRenderType prepared, ExecuteInfo info) {
      if (!this.read) {
         return false;
      } else {
         EntityProgram program;
         if (element == this.recordedElement) {
            program = this.recordedProgram;
         } else {
            program = this.programs.get(element.element());
            this.recordedElement = element;
            this.recordedProgram = program;
         }

         if (program == null) {
            this.end();
            return this.refuse(element, "missing:" + element.element(), true, "the load left no program for the " + element.element() + " piece");
         } else if (this.drawing != program && !this.begin(device, element, program, prepared)) {
            return false;
         } else {
            Texture texture = image(prepared);
            program.texture(
               texture == null ? null : (element.intensity() ? GlyphIntensity.view(texture.textureView()) : texture.textureView()),
               texture == null ? null : texture.sampler()
            );
            GraphicsApi.setPipeline(this.open, this.bound);
            this.scissor(prepared.scissorState());
            program.bind(this.open);
            if (program.readsGameTransforms()) {
               this.open.setUniform("DynamicTransforms", prepared.dynamicTransforms());
            }

            this.open.setVertexBuffer(0, info.vertexBuffer().slice());
            this.open.setIndexBuffer(info.indexBuffer(), info.indexType());
            this.open.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
            return true;
         }
      }
   }

   private boolean begin(GpuDevice device, EntityDraw.Element element, EntityProgram program, PreparedRenderType prepared) {
      this.end();
      if (!element.shadow()) {
         this.owner.beginFrame();
         if (!this.owner.openTargets(device)) {
            return this.refuse(element, "targets", "the colour targets could not be opened this frame");
         }

         if (!this.shown()) {
            return this.refuse(element, "warming", "the chain is still compiling, so nothing written to the pack's targets would reach the screen yet");
         }
      }

      RenderPipeline pipeline = program.prepare(device, element.modelView(), HandDraw.bob(), HandDraw.volume());
      if (pipeline == null) {
         return this.refuse(
            element,
            "prepare:" + (element.glint() ? element.element() : element.program()),
            true,
            "the " + element.element() + " program refused to prepare, which it says on its own line above"
         );
      } else {
         GpuTextureView colour = GameRender.drawColour(prepared);
         GpuTextureView depth = GameRender.drawDepth(prepared);
         RenderPassDescriptor descriptor = program.descriptor(colour, depth);
         if (descriptor == null && element.shadow()) {
            return this.refuse(element, "no shadow map", "the shadow map has no image, so there is nothing for the caster to be drawn into");
         } else if (descriptor == null && !program.plain()) {
            return this.refuse(element, "unallocated", "one of the pack's colour targets has no image yet");
         } else {
            CommandEncoder encoder = device.createCommandEncoder();
            this.open = descriptor == null
               ? encoder.createRenderPass(() -> "Velorium entity", colour, Optional.empty(), depth, OptionalDouble.empty())
               : GeometryHold.open(encoder, descriptor);
            this.drawing = program;
            this.bound = pipeline;
            return true;
         }
      }
   }

   private boolean refuse(EntityDraw.Element element, String reason, boolean lasting, String why) {
      if (this.refused.add(reason)) {
         Velorium.logger()
            .warn(
               "A draw of the {} {} because {}. {}",
               new Object[]{
                  element.family(),
                  element.shadow() ? "was dropped out of the shadow map" : "went back to the game's own shader",
                  why,
                  lasting
                     ? "It is settled for as long as this pack is loaded, so this geometry is drawn by the game on every frame until the pack is read again, steadily rather than as a flicker"
                     : "It is then lit by the game for that frame and by the pack on the frames it is served, which reads on screen as a flicker"
               }
            );
      }

      return false;
   }

   private boolean refuse(EntityDraw.Element element, String reason, String why) {
      return this.refuse(element, reason, false, why);
   }

   private void dropped(RenderPipeline pipeline) {
      if (this.droppedPipelines.add(pipeline)) {
         if (pipeline == RenderPipelines.GLINT) {
            Velorium.logger()
               .info(
                  "An enchantment's glint is left out of the shadow map. Iris has a row for it and cancels the foil while the map is filled, so almost nothing reaches that row there either; what this leaves out is the little it would have drawn, and what it costs is a foil quad missing from a map the item under it already fills, so a shadow keeps its shape and loses a tint"
               );
         } else {
            Velorium.logger()
               .warn(
                  "What the game draws with {} casts no shadow this frame, for whichever reason is given above, or because this engine has no shadow row for it. It is dropped rather than handed back: inside the light's walk the game would open its own pass on the target its render type names, which at that point in the frame carries the finished picture",
                  pipeline.getLocation()
               );
         }
      }
   }

   private void end() {
      RenderPass pass = this.open;
      this.open = null;
      this.drawing = null;
      this.bound = null;
      if (pass != null) {
         pass.close();
      }
   }

   private void scissor(ScissorState state) {
      if (state.enabled()) {
         this.open.enableScissor(state.x(), state.y(), state.width(), state.height());
      } else {
         this.open.disableScissor();
      }
   }

   private static Texture image(PreparedRenderType prepared) {
      for (Texture texture : prepared.textures()) {
         if ("Sampler0".equals(texture.name())) {
            return texture;
         }
      }

      return null;
   }

   private void read(OpenedPack shared) {
      try {
         this.readPrograms(shared);
      } finally {
         this.read = true;
      }
   }

   private void readPrograms(OpenedPack shared) {
      List<EntityDraw.Element> served = ELEMENTS.values().stream().filter(EntityDraw::decodable).toList();
      boolean glint = (wanted || HandDraw.wanted()) && decodable(GLINT_EARLY);
      List<List<EntityDraw.Element>> groups = new ArrayList<>();
      List<EntityDraw.Element> eyes = wanted ? fixed() : List.of();
      if (wanted) {
         List<EntityDraw.Element> family = Stream.concat(served.stream(), served.stream().map(element -> BLOCK_ELEMENTS.get(element.pipeline()))).toList();
         groups.add(family.stream().filter(element -> !element.afterStage()).toList());
         groups.add(family.stream().filter(EntityDraw.Element::afterStage).toList());
         groups.add(eyes.stream().filter(element -> !element.lines()).toList());
         groups.add(eyes.stream().filter(EntityDraw.Element::lines).toList());
         if (decodable(CRUMBLING_EARLY)) {
            groups.add(List.of(CRUMBLING_EARLY));
            groups.add(List.of(CRUMBLING_LATE));
         }
      }

      if (HandDraw.wanted()) {
         groups.add(twinsOf(served, HAND_ELEMENTS));
         groups.add(twinsOf(served, HAND_WATER_ELEMENTS));
      }

      if (wanted && glint) {
         groups.add(List.of(GLINT_EARLY));
         groups.add(List.of(GLINT_LATE));
      }

      if (HandDraw.wanted() && glint) {
         groups.add(List.of(GLINT_HAND));
         groups.add(List.of(GLINT_HAND_WATER));
      }

      if (wanted && TerrainDraw.shadowsAsked() && this.values.shadowCasters().anyFeature()) {
         groups.add(twinsOf(Stream.concat(served.stream(), eyes.stream()).toList(), SHADOW_ELEMENTS));
      }

      List<EntityDraw.Element> asked = groups.stream().flatMap(Collection::stream).toList();
      if (!asked.isEmpty()) {
         try {
            List<PackProgram.GeometryElement> names = asked.stream().map(EntityDraw.Element::asked).toList();
            Map<String, PackProgram.Loaded> loaded = shared != null
               ? PackProgram.loadGeometry(shared, this.place, names)
               : PackProgram.loadGeometry(this.packPath, this.place, names, this.chosen, this.profile);
            if (loaded.isEmpty()) {
               Velorium.logger()
                  .info(
                     "{} serves nothing in {} for the entities, the hand or the glint, so the game keeps its own shader for them",
                     this.packPath.getFileName(),
                     this.place.isEmpty() ? "its root" : this.place
                  );
               return;
            }

            this.recordedElement = null;
            this.recordedProgram = null;
            groups.forEach(group -> this.keep((List<EntityDraw.Element>)group, loaded));
         } catch (RuntimeException | IOException var9) {
            Velorium.logger()
               .error("Could not prepare the entity programs of " + this.packPath.getFileName() + ", so the game keeps its own shader for them", var9);
         }
      }
   }

   private static boolean decodable(EntityDraw.Element element) {
      VertexFormat format = element.pipeline().getVertexFormatBinding(0);
      if (element.format().equals(format)) {
         return true;
      } else {
         Velorium.logger()
            .warn(
               "The game draws the {} with {} and this engine decodes {} for it, so the game keeps its own shader for it",
               new Object[]{element.element(), format, element.format()}
            );
         return false;
      }
   }

   private static List<EntityDraw.Element> twinsOf(List<EntityDraw.Element> served, Map<RenderPipeline, EntityDraw.Element> table) {
      return served.stream().map(element -> table.get(element.pipeline())).filter(Objects::nonNull).toList();
   }

   private static List<EntityDraw.Element> fixed() {
      return FIXED.values().stream().filter(EntityDraw::decodable).toList();
   }

   private void keep(List<EntityDraw.Element> group, Map<String, PackProgram.Loaded> loaded) {
      Map<EntityDraw.Half, List<ChainPlan.Attachment>> byFile = new LinkedHashMap<>();

      for (EntityDraw.Element element : group) {
         PackProgram.Loaded one = loaded.get(element.element());
         if (one != null) {
            EntityDraw.Half half = new EntityDraw.Half(servedBy(one), element.afterStage(), element.shadow());
            if (!byFile.containsKey(half)) {
               List<ChainPlan.Attachment> writes = this.writes(half, one);
               if (writes == null) {
                  return;
               }

               byFile.put(half, writes);
            }
         }
      }

      group.stream()
         .filter(elementx -> loaded.containsKey(elementx.element()))
         .forEach(
            elementx -> this.programs
               .put(
                  elementx.element(),
                  EntityProgram.of(
                     loaded.get(elementx.element()),
                     elementx,
                     this.values,
                     this.load,
                     byFile.get(new EntityDraw.Half(servedBy(loaded.get(elementx.element())), elementx.afterStage(), elementx.shadow())),
                     this.chainTargets,
                     this.targets,
                     this.chainRuns
                  )
               )
         );
   }

   private List<ChainPlan.Attachment> writes(EntityDraw.Half half, PackProgram.Loaded loaded) {
      if (half.shadow()) {
         return List.of();
      } else {
         Optional<ChainPlan.Pass> geometry = this.plan.geometryOf(half.servedBy(), half.afterStage());
         if (geometry.isPresent() && !geometry.get().size().equals(TargetSize.ofScreen())) {
            Velorium.logger()
               .warn(
                  "{} writes targets the pack asked to be scaled, so they cannot share a pass with the game's own target and the game keeps its own shader for that half of what it serves",
                  half.servedBy()
               );
            return null;
         } else {
            List<ChainPlan.Attachment> attachments = geometry.map(ChainPlan.Pass::attachments).orElse(List.of());
            if (half.afterStage()) {
               return attachments;
            } else if (GeometryProgram.covers(notes(loaded), attachments.size(), this.chainRuns)) {
               return attachments;
            } else if (this.chainRuns && !this.seeded) {
               Velorium.logger()
                  .info(
                     "The scene seed is off, and it is the only way the first output of an opaque piece reaches the pack's picture, so the game keeps its own shader for what {} serves: served, it would write every other draw buffer and no colour",
                     half.servedBy()
                  );
               return null;
            } else if (attachments.isEmpty()) {
               return attachments;
            } else {
               Optional<ChainPlan.Seed> seed = this.plan.seed();
               if (!ChainPlan.leadsWithSeed(seed.orElse(null), geometry.orElse(null))) {
                  ChainPlan.Attachment first = attachments.get(0);
                  Velorium.logger()
                     .warn(
                        "{} writes {} first and the scene seed paints {}, so the first output of an opaque piece would be carried into a target the pack did not ask for: the game keeps its own shader for that half",
                        new Object[]{
                           half.servedBy(),
                           TargetName.canonical(first.target()),
                           seed.<String>map(where -> TargetName.canonical(where.target())).orElse("nothing")
                        }
                     );
                  return null;
               } else {
                  return attachments;
               }
            }
         }
      }
   }

   private static TranslatedUnit.Notes notes(PackProgram.Loaded loaded) {
      return loaded.program().stages().get(ProgramStage.FRAGMENT).notes();
   }

   private static String servedBy(PackProgram.Loaded loaded) {
      return loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
   }

   @Override
   Collection<EntityProgram> programs() {
      return this.programs.values();
   }

   @Override
   void rotate() {
      this.end();
      opaqueFeatures(false);
      translucentFeatures(false);
      if (this.read) {
         this.programs.values().forEach(FamilyProgram::rotate);
      }
   }

   @Override
   void release() {
      this.end();
      this.programs.values().forEach(FamilyProgram::release);
      this.programs.clear();
      this.recordedElement = null;
      this.recordedProgram = null;
      this.refused.clear();
      this.droppedPipelines.clear();
      this.read = false;
   }

   static {
      put(new EntityDraw.Element(RenderPipelines.ENTITY_SOLID, "solid", "gbuffers_entities", AlphaTest.OFF));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_SOLID_Z_OFFSET_FORWARD, "solid_offset", "gbuffers_entities", AlphaTest.OFF));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_CUTOUT, "cutout", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_CUTOUT_CULL, "cutout_cull", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_CUTOUT_Z_OFFSET, "cutout_offset", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_CUTOUT_DISSOLVE, "cutout_dissolve", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ARMOR_CUTOUT_NO_CULL, "armor", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ARMOR_DECAL_CUTOUT_NO_CULL, "armor_decal", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.END_CRYSTAL_BEAM, "crystal_beam", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ITEM_CUTOUT, "item", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_TRANSLUCENT, "translucent", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_TRANSLUCENT_CULL, "translucent_cull", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(GamePipelines.armorTranslucent(), "armor_translucent", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ITEM_TRANSLUCENT, "item_translucent", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.BANNER_PATTERN, "banner", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENTITY_SHADOW, "ground_shadow", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.BREEZE_WIND, "breeze_wind", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.ENERGY_SWIRL, "energy_swirl", "gbuffers_entities", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.TEXT, "text", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.TEXT_GRAYSCALE, "text_grayscale", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.TEXT_POLYGON_OFFSET, "text_offset", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.TEXT_GRAYSCALE_POLYGON_OFFSET, "text_grayscale_offset", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.TEXT_SEE_THROUGH, "text_see_through", "gbuffers_entities_translucent", CUTOUT));
      put(new EntityDraw.Element(RenderPipelines.TEXT_GRAYSCALE_SEE_THROUGH, "text_grayscale_see_through", "gbuffers_entities_translucent", CUTOUT));
      RenderPipeline background = GamePipelines.textBackground();
      if (background != null) {
         put(new EntityDraw.Element(background, "text_background", "gbuffers_entities_translucent", CUTOUT));
      }

      RenderPipeline seeThrough = GamePipelines.textBackgroundSeeThrough();
      if (seeThrough != null) {
         put(new EntityDraw.Element(seeThrough, "text_background_see_through", "gbuffers_entities_translucent", CUTOUT));
      }

      BLOCK_ELEMENTS = new LinkedHashMap<>();
      ELEMENTS.values().stream().map(EntityDraw::blockTwin).forEach(element -> BLOCK_ELEMENTS.put(element.pipeline(), element));
      HAND_ELEMENTS = new LinkedHashMap<>();
      HAND_WATER_ELEMENTS = new LinkedHashMap<>();
      twins(HAND_ELEMENTS, "hand_", "gbuffers_hand", RenderStage.HAND_SOLID, false);
      twins(HAND_WATER_ELEMENTS, "hand_water_", "gbuffers_hand_water", RenderStage.HAND_TRANSLUCENT, true);
      SHADOW_ELEMENTS = new LinkedHashMap<>();
      shadowTwins(ELEMENTS);
      GLINT_EARLY = glint("glint", RenderStage.NONE, false);
      GLINT_LATE = glint("glint_late", RenderStage.NONE, true);
      GLINT_HAND = glint("hand_glint", RenderStage.HAND_SOLID, false);
      GLINT_HAND_WATER = glint("hand_water_glint", RenderStage.HAND_TRANSLUCENT, true);
      CRUMBLING_EARLY = crumbling("crumbling", false);
      CRUMBLING_LATE = crumbling("crumbling_late", true);
      FIXED = new LinkedHashMap<>();
      FIXED.put(
         RenderPipelines.EYES, new EntityDraw.Element(RenderPipelines.EYES, "eyes", "gbuffers_spidereyes", AlphaTest.NON_ZERO, RenderStage.NONE, false, true)
      );
      FIXED.put(
         RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE,
         new EntityDraw.Element(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE, "eyes_emissive", "gbuffers_spidereyes", CUTOUT, RenderStage.NONE, false, true)
      );
      FIXED.put(RenderPipelines.SOLID_BLOCK, new EntityDraw.Element(RenderPipelines.SOLID_BLOCK, "moving_solid", "gbuffers_terrain_solid", AlphaTest.OFF));
      FIXED.put(
         RenderPipelines.CUTOUT_BLOCK, new EntityDraw.Element(RenderPipelines.CUTOUT_BLOCK, "moving_cutout", "gbuffers_terrain_cutout", AlphaTest.CUTOUT)
      );
      FIXED.put(RenderPipelines.TRANSLUCENT_BLOCK, new EntityDraw.Element(RenderPipelines.TRANSLUCENT_BLOCK, "moving_translucent", "gbuffers_block", CUTOUT));
      FIXED.put(
         RenderPipelines.LINES, new EntityDraw.Element(RenderPipelines.LINES, "lines", "gbuffers_line", AlphaTest.OFF, RenderStage.OUTLINE, false, false)
      );
      FIXED.put(
         RenderPipelines.LINES_TRANSLUCENT,
         new EntityDraw.Element(RenderPipelines.LINES_TRANSLUCENT, "lines_translucent", "gbuffers_line", AlphaTest.OFF, RenderStage.OUTLINE, false, false)
      );
      FIXED.put(
         RenderPipelines.SECONDARY_BLOCK_OUTLINE,
         new EntityDraw.Element(RenderPipelines.SECONDARY_BLOCK_OUTLINE, "outline_secondary", "gbuffers_line", AlphaTest.OFF, RenderStage.OUTLINE, false, false)
      );
      shadowTwins(FIXED);
   }

   record Element(RenderPipeline pipeline, String element, String program, AlphaTest alphaTest, RenderStage stage, boolean afterDeferred, boolean fullbright) {
      Element(RenderPipeline pipeline, String element, String program, AlphaTest alphaTest) {
         this(pipeline, element, program, alphaTest, RenderStage.NONE, false, false);
      }

      Element(RenderPipeline pipeline, String element, String program, AlphaTest alphaTest, RenderStage stage, boolean afterDeferred) {
         this(pipeline, element, program, alphaTest, stage, afterDeferred, false);
      }

      boolean hand() {
         return this.stage == RenderStage.HAND_SOLID || this.stage == RenderStage.HAND_TRANSLUCENT;
      }

      boolean shadow() {
         return "shadow_entities".equals(this.program) || "shadow_cutout".equals(this.program) || "shadow_water".equals(this.program);
      }

      boolean glint() {
         return this.pipeline == RenderPipelines.GLINT;
      }

      boolean crumbling() {
         return this.pipeline == RenderPipelines.CRUMBLING;
      }

      boolean movingBlock() {
         return EntityMesh.movingBlock(this.pipeline);
      }

      boolean lines() {
         return this.pipeline == RenderPipelines.LINES
            || this.pipeline == RenderPipelines.LINES_TRANSLUCENT
            || this.pipeline == RenderPipelines.SECONDARY_BLOCK_OUTLINE;
      }

      boolean text() {
         return EntityDraw.TEXT_FORMATS.containsKey(this.pipeline);
      }

      boolean intensity() {
         return EntityDraw.TEXT_INTENSITY.contains(this.pipeline);
      }

      VertexFormat format() {
         if (this.glint()) {
            return DefaultVertexFormat.POSITION_TEX;
         } else if (this.lines()) {
            return DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH;
         } else {
            VertexFormat glyph = EntityDraw.TEXT_FORMATS.get(this.pipeline);
            if (glyph != null) {
               return glyph;
            } else if (this.movingBlock()) {
               return EntityMesh.movingBlockFormat();
            } else {
               return this.crumbling() ? DefaultVertexFormat.BLOCK : EntityMesh.format();
            }
         }
      }

      List<String> bound() {
         return this.text() ? this.format().getElements().stream().<String>map(VertexFormatElement::name).toList() : this.inputs().elements();
      }

      VertexInputs inputs() {
         if (this.glint()) {
            return VertexInputs.GLINT;
         } else if (this.crumbling()) {
            return VertexInputs.CRUMBLING;
         } else if (this.movingBlock()) {
            return VertexInputs.MOVING_BLOCK;
         } else if (this.lines()) {
            return VertexInputs.LINES;
         } else if (this.text()) {
            return VertexInputs.GLYPH;
         } else {
            return this.fullbright ? VertexInputs.ENTITY_FULLBRIGHT : VertexInputs.ENTITY;
         }
      }

      String family() {
         if (this.shadow()) {
            return "entities in the shadow map";
         } else if (this.glint()) {
            return "glint";
         } else if (this.crumbling()) {
            return "block breaking";
         } else if (this.movingBlock()) {
            return this.shadow() ? "moving blocks in the shadow map" : "moving blocks";
         } else if (this.lines()) {
            return "block outline";
         } else if (this.text()) {
            return "text";
         } else {
            return this.hand() ? "hand" : "entities";
         }
      }

      boolean afterStage() {
         if (this.shadow()) {
            return false;
         } else {
            return !this.hand() && !this.glint() && !this.crumbling() ? this.blended() && !GamePipelines.solidPhase(this.pipeline) : this.afterDeferred;
         }
      }

      boolean covers() {
         return !this.shadow() && !this.afterStage();
      }

      private PackProgram.GeometryElement asked() {
         return new PackProgram.GeometryElement(this.element, this.program, this.alphaTest, this.inputs(), this.bound(), this.covers());
      }

      boolean blended() {
         return GraphicsApi.colorTarget(this.pipeline).blendFunction().isPresent();
      }

      private Matrix4fc modelView() {
         return this.hand() ? RenderSystem.getModelViewMatrixCopy() : null;
      }
   }

   private record Half(String servedBy, boolean afterStage, boolean shadow) {
   }
}
