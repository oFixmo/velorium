package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.model.RenderStage;
import dev.velorium.pack.model.TargetSize;
import dev.velorium.pack.option.OptionValue;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.joml.Matrix4fc;
import org.joml.Vector4fc;

public final class SkyDraw extends FamilyDraw {
   private static volatile boolean wanted;
   private static final Map<String, SkyDraw.Element> ELEMENTS = new LinkedHashMap<>();
   private static final String DISC = "Sky disc";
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
   private final ColorTargets targets;
   private final Map<String, SkyProgram> programs = new LinkedHashMap<>();
   private final HorizonCone horizon = new HorizonCone();
   private volatile boolean read;
   private SkyProgram drawing;

   private static void put(SkyDraw.Element element) {
      ELEMENTS.put(element.label(), element);
   }

   SkyDraw(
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
      this.targets = targets;
   }

   static void wanted(boolean asked) {
      wanted = asked;
   }

   static boolean wanted() {
      return wanted;
   }

   void prefetch() {
      this.prefetch(null);
   }

   @Override
   void prefetch(OpenedPack shared) {
      if (!this.read && wanted()) {
         this.read(shared);
      }
   }

   public static boolean serves() {
      return PackChain.sky() != null && wanted;
   }

   public static float sunPathRotation() {
      SkyDraw draw = PackChain.sky();
      return draw == null ? 0.0F : draw.values.sunPathRotation();
   }

   public static RenderPipeline element(String label, Matrix4fc modelView, Vector4fc colour) {
      SkyDraw draw = PackChain.sky();
      GpuDevice device = RenderSystem.tryGetDevice();
      SkyDraw.Element element = ELEMENTS.get(label);
      if (draw != null && wanted && device != null && element != null) {
         try {
            return draw.prepare(device, element, modelView, colour);
         } catch (GpuDeviceLossException var7) {
            throw var7;
         } catch (RuntimeException var8) {
            wanted = false;
            Velorium.logger().error("Velorium stopped drawing the sky after an error", var8);
            return null;
         }
      } else {
         return null;
      }
   }

   public static boolean draws(String label) {
      SkyDraw draw = PackChain.sky();
      SkyDraw.Element element = ELEMENTS.get(label);
      return draw != null && wanted && element != null ? draw.values.skyElements().allows(element.directive()) : true;
   }

   public static RenderPassDescriptor descriptor(GpuTextureView colour, GpuTextureView depth) {
      SkyDraw draw = PackChain.sky();
      return draw != null && draw.drawing != null ? draw.drawing.descriptor(colour, depth) : null;
   }

   private boolean shown() {
      return !this.chainRuns || this.owner.drawable();
   }

   public static void texture(GpuTextureView view, GpuSampler sampler) {
      SkyDraw draw = PackChain.sky();
      if (draw != null && draw.drawing != null) {
         draw.drawing.texture(view, sampler);
      }
   }

   public static void horizon(RenderPass pass, RenderPipeline bound) {
      SkyDraw draw = PackChain.sky();
      if (draw != null && draw.drawing != null && draw.drawing.owns(bound) && draw.cone()) {
         draw.horizon.draw(pass, draw.drawing.path(), TerrainDraw.opaqueMask());
      }
   }

   private boolean cone() {
      return this.values.skyElements().sky();
   }

   public static void bind(RenderPass pass, RenderPipeline bound) {
      SkyDraw draw = PackChain.sky();
      if (draw != null && draw.drawing != null && draw.drawing.owns(bound)) {
         draw.drawing.bind(pass);
      }
   }

   private void read(OpenedPack shared) {
      try {
         List<String> off = ELEMENTS.values()
            .stream()
            .map(SkyDraw.Element::directive)
            .filter(directive -> !directive.isEmpty() && !this.values.skyElements().allows(directive))
            .toList();
         if (!off.isEmpty()) {
            Velorium.logger()
               .info(
                  "{} draws its own {}, so where the game draws one this engine draws neither it nor a shader of the pack's in its place",
                  this.packPath.getFileName(),
                  String.join(" and ", off)
               );
         }

         try {
            List<PackProgram.SkyElement> asked = ELEMENTS.values().stream().map(SkyDraw.Element::asked).toList();
            Map<String, PackProgram.Loaded> loaded = shared != null
               ? PackProgram.loadSky(shared, this.place, asked)
               : PackProgram.loadSky(this.packPath, this.place, asked, this.chosen, this.profile);
            Map<String, List<ChainPlan.Attachment>> byProgram = new LinkedHashMap<>();
            ELEMENTS.values().forEach(element -> byProgram.computeIfAbsent(element.program(), this::writes));
            List<String> behind = this.behind(loaded, byProgram);
            if (!behind.isEmpty()) {
               Velorium.logger()
                  .info(
                     "{} has nowhere of its own for the {} of its sky, so the whole of the sky keeps the game's target and the scene seed brings it across",
                     this.packPath.getFileName(),
                     String.join(", ", behind)
                  );
               byProgram.clear();
            }

            ELEMENTS.values()
               .stream()
               .filter(element -> loaded.containsKey(element.element()))
               .forEach(
                  element -> this.programs
                     .put(
                        element.label(),
                        SkyProgram.of(
                           loaded.get(element.element()),
                           element,
                           this.values,
                           this.load,
                           byProgram.getOrDefault(element.program(), List.of()),
                           this.chainTargets,
                           this.targets,
                           this.chainRuns
                        )
                     )
               );
            List<String> missing = ELEMENTS.values().stream().filter(element -> !loaded.containsKey(element.element())).map(SkyDraw.Element::element).toList();
            if (!missing.isEmpty()) {
               Velorium.logger()
                  .info(
                     "{} serves nothing in {} for the {} of its sky, so where the game draws one it keeps its own shader",
                     new Object[]{this.packPath.getFileName(), this.place.isEmpty() ? "its root" : this.place, String.join(", ", missing)}
                  );
            }
         } catch (RuntimeException | IOException var11) {
            Velorium.logger().error("Could not prepare the sky programs of " + this.packPath.getFileName() + ", so the game keeps its own sky", var11);
         }
      } finally {
         this.read = true;
      }
   }

   private List<ChainPlan.Attachment> writes(String program) {
      return this.plan
         .sky(program)
         .filter(
            sky -> {
               if (sky.size().equals(TargetSize.ofScreen())) {
                  return true;
               } else {
                  Velorium.logger()
                     .warn("{} writes targets the pack asked to be scaled, so every piece of the sky it draws keeps the game's own target", sky.program());
                  return false;
               }
            }
         )
         .map(ChainPlan.Pass::attachments)
         .orElse(List.of());
   }

   private List<String> behind(Map<String, PackProgram.Loaded> loaded, Map<String, List<ChainPlan.Attachment>> byProgram) {
      return ELEMENTS.values()
         .stream()
         .filter(element -> this.values.skyElements().allows(element.directive()))
         .filter(element -> !loaded.containsKey(element.element()) || byProgram.get(element.program()).isEmpty())
         .map(SkyDraw.Element::element)
         .toList();
   }

   private RenderPipeline prepare(GpuDevice device, SkyDraw.Element element, Matrix4fc modelView, Vector4fc colour) {
      if (!this.read) {
         return null;
      } else {
         SkyProgram program = this.programs.get(element.label());
         this.drawing = program;
         if (program == null) {
            return null;
         } else {
            this.owner.beginFrame();
            if (!this.owner.openTargets(device)) {
               return null;
            } else if (!this.shown()) {
               return null;
            } else {
               RenderPipeline pipeline = program.prepare(device, element.rotated() ? modelView : null, colour);
               if (pipeline != null && "Sky disc".equals(element.label()) && this.cone()) {
                  this.horizon.update(device);
               }

               return pipeline;
            }
         }
      }
   }

   @Override
   Collection<SkyProgram> programs() {
      return this.programs.values();
   }

   @Override
   void rotate() {
      this.drawing = null;
      if (this.read) {
         this.programs.values().forEach(FamilyProgram::rotate);
      }
   }

   @Override
   void release() {
      this.programs.values().forEach(FamilyProgram::release);
      this.programs.clear();
      this.horizon.release();
      this.drawing = null;
      this.read = false;
   }

   static {
      put(
         new SkyDraw.Element(
            "Sky disc",
            "gbuffers_skybasic",
            "disc",
            DefaultVertexFormat.POSITION,
            PrimitiveTopology.TRIANGLE_FAN,
            Optional.empty(),
            true,
            false,
            RenderStage.SKY,
            ""
         )
      );
      put(
         new SkyDraw.Element(
            "Sky dark",
            "gbuffers_skybasic",
            "dark",
            DefaultVertexFormat.POSITION,
            PrimitiveTopology.TRIANGLE_FAN,
            Optional.empty(),
            true,
            true,
            RenderStage.VOID,
            ""
         )
      );
      put(
         new SkyDraw.Element(
            "Stars",
            "gbuffers_skybasic",
            "stars",
            DefaultVertexFormat.POSITION,
            PrimitiveTopology.QUADS,
            Optional.of(BlendFunction.OVERLAY),
            false,
            true,
            RenderStage.STARS,
            ""
         )
      );
      put(
         new SkyDraw.Element(
            "Sunrise sunset",
            "gbuffers_skybasic",
            "sunrise",
            DefaultVertexFormat.POSITION_COLOR,
            PrimitiveTopology.TRIANGLE_FAN,
            Optional.of(BlendFunction.TRANSLUCENT),
            false,
            true,
            RenderStage.SUNSET,
            ""
         )
      );
      put(
         new SkyDraw.Element(
            "Sky sun",
            "gbuffers_skytextured",
            "sun",
            DefaultVertexFormat.POSITION_TEX,
            PrimitiveTopology.QUADS,
            Optional.of(BlendFunction.OVERLAY),
            false,
            true,
            RenderStage.SUN,
            "sun"
         )
      );
      put(
         new SkyDraw.Element(
            "Sky moon",
            "gbuffers_skytextured",
            "moon",
            DefaultVertexFormat.POSITION_TEX,
            PrimitiveTopology.QUADS,
            Optional.of(BlendFunction.OVERLAY),
            false,
            true,
            RenderStage.MOON,
            "moon"
         )
      );
      put(
         new SkyDraw.Element(
            "End sky",
            "gbuffers_skytextured",
            "endsky",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            PrimitiveTopology.QUADS,
            Optional.of(BlendFunction.TRANSLUCENT),
            true,
            false,
            RenderStage.CUSTOM_SKY,
            ""
         )
      );
      put(
         new SkyDraw.Element(
            "End flash",
            "gbuffers_skytextured",
            "endflash",
            DefaultVertexFormat.POSITION_TEX,
            PrimitiveTopology.QUADS,
            Optional.of(BlendFunction.OVERLAY),
            false,
            true,
            RenderStage.CUSTOM_SKY,
            ""
         )
      );
   }

   record Element(
      String label,
      String program,
      String element,
      VertexFormat format,
      PrimitiveTopology topology,
      Optional<BlendFunction> blend,
      boolean covers,
      boolean rotated,
      RenderStage stage,
      String directive
   ) {
      private PackProgram.SkyElement asked() {
         return new PackProgram.SkyElement(
            this.element, this.program, this.format.getElements().stream().<String>map(VertexFormatElement::name).toList(), this.covers
         );
      }
   }
}
