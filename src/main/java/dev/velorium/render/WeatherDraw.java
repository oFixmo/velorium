package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.VertexInputs;
import dev.velorium.pack.model.AlphaTest;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class WeatherDraw extends FamilyDraw {
   private static volatile boolean wanted;
   private static final String PROGRAM = "gbuffers_weather";
   private static final AlphaTest CUTOUT = AlphaTest.ONE_TENTH;
   private static final Map<RenderPipeline, WeatherDraw.Element> ELEMENTS = new LinkedHashMap<>();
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
   private final Map<String, WeatherProgram> programs = new LinkedHashMap<>();
   private volatile boolean read;
   private final Set<String> refused = new LinkedHashSet<>();
   private WeatherProgram drawing;
   private RenderPassDescriptor descriptor;

   private static void put(WeatherDraw.Element element) {
      ELEMENTS.put(element.pipeline(), element);
   }

   WeatherDraw(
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

   public static boolean draws() {
      WeatherDraw draw = PackChain.weather();
      return draw == null || !wanted || draw.values.weather().drawn();
   }

   public static boolean splashes() {
      WeatherDraw draw = PackChain.weather();
      return draw == null || !wanted || draw.values.weather().particles();
   }

   public static boolean depth() {
      WeatherDraw draw = PackChain.weather();
      return draw != null && draw.values.rainDepth();
   }

   public static RenderPipeline element(RenderPipeline game, GpuTextureView colour, GpuTextureView depth) {
      WeatherDraw draw = PackChain.weather();
      GpuDevice device = RenderSystem.tryGetDevice();
      WeatherDraw.Element element = ELEMENTS.get(game);
      if (draw != null && wanted && device != null && element != null) {
         try {
            return draw.prepare(device, element, colour, depth);
         } catch (GpuDeviceLossException var7) {
            throw var7;
         } catch (RuntimeException var8) {
            wanted = false;
            Velorium.logger().error("Velorium stopped drawing the weather after an error", var8);
            return null;
         }
      } else {
         return null;
      }
   }

   public static RenderPassDescriptor descriptor() {
      WeatherDraw draw = PackChain.weather();
      return draw == null ? null : draw.descriptor;
   }

   public static void texture(GpuTextureView view, GpuSampler sampler) {
      WeatherDraw draw = PackChain.weather();
      if (draw != null && draw.drawing != null) {
         draw.drawing.texture(view, sampler);
      }
   }

   public static void bind(RenderPass pass, RenderPipeline bound) {
      WeatherDraw draw = PackChain.weather();
      if (draw != null && draw.drawing != null && draw.drawing.owns(bound)) {
         draw.drawing.bind(pass);
      }
   }

   private boolean shown() {
      return !this.chainRuns || this.owner.drawable();
   }

   private RenderPipeline prepare(GpuDevice device, WeatherDraw.Element element, GpuTextureView colour, GpuTextureView depth) {
      if (!this.read) {
         return null;
      } else {
         this.descriptor = null;
         WeatherProgram program = this.programs.get(element.element());
         this.drawing = program;
         if (program == null) {
            return null;
         } else if (GameRender.weatherApart()) {
            this.drawing = null;
            return this.refuse(
               "fabulous",
               "the game's improved transparency is on, so it draws its weather into a target of its own that it composes afterwards, and the pack's colour targets cannot be attached beside it. This engine turns that option off when the pack is loaded, as Iris does when shaders are enabled, so reaching this line means it was turned back on afterwards. Turning it off again gives the pack's rain back"
            );
         } else {
            this.owner.beginFrame();
            if (!this.owner.openTargets(device)) {
               this.drawing = null;
               return null;
            } else if (!this.shown()) {
               this.drawing = null;
               return null;
            } else {
               RenderPipeline pipeline = program.prepare(device);
               if (pipeline == null) {
                  this.drawing = null;
                  return this.refuse(
                     "prepare:" + element.element(),
                     "the "
                        + element.element()
                        + " program refused to prepare, which it says on its own line above. That is settled for as long as this pack is loaded, so every frame the game picks that pipeline for draws its own rain, steadily rather than as a flicker"
                  );
               } else {
                  this.descriptor = program.descriptor(colour, depth);
                  if (this.descriptor == null && !program.plain()) {
                     this.drawing = null;
                     return this.refuse(
                        "unallocated",
                        "one of the pack's colour targets had no image yet on some frame, so the pass the curtain wanted could not be built then. That comes and goes with the frame rather than lasting"
                     );
                  } else {
                     return pipeline;
                  }
               }
            }
         }
      }
   }

   private RenderPipeline refuse(String reason, String why) {
      if (this.refused.add(reason)) {
         Velorium.logger().warn("The rain and the snow went back to the game's own shader because {}", why);
      }

      return null;
   }

   private void read(OpenedPack shared) {
      try {
         List<PackProgram.GeometryElement> asked = ELEMENTS.values().stream().map(WeatherDraw.Element::asked).toList();
         Map<String, PackProgram.Loaded> loaded = shared != null
            ? PackProgram.loadGeometry(shared, this.place, asked)
            : PackProgram.loadGeometry(this.packPath, this.place, asked, this.chosen, this.profile);
         if (!loaded.isEmpty()) {
            List<ChainPlan.Attachment> writes = this.writes(loaded.values().iterator().next());
            if (writes == null) {
               return;
            }

            ELEMENTS.values()
               .stream()
               .filter(element -> loaded.containsKey(element.element()))
               .forEach(
                  element -> this.programs
                     .put(
                        element.element(),
                        WeatherProgram.of(
                           loaded.get(element.element()), element, this.values, this.load, writes, this.chainTargets, this.targets, this.chainRuns
                        )
                     )
               );
            return;
         }

         Velorium.logger()
            .info(
               "{} serves nothing in {} for the weather, so the game keeps its own shader for the rain and the snow",
               this.packPath.getFileName(),
               this.place.isEmpty() ? "its root" : this.place
            );
      } catch (RuntimeException | IOException var8) {
         Velorium.logger()
            .error(
               "Could not prepare the weather program of " + this.packPath.getFileName() + ", so the game keeps its own shader for the rain and the snow", var8
            );
         return;
      } finally {
         this.read = true;
      }
   }

   private List<ChainPlan.Attachment> writes(PackProgram.Loaded loaded) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      Optional<ChainPlan.Pass> geometry = this.plan.geometryOf(servedBy, true);
      if (geometry.isEmpty()) {
         return List.of();
      } else {
         ChainPlan.Pass pass = geometry.get();
         if (!pass.size().equals(TargetSize.ofScreen())) {
            Velorium.logger()
               .warn(
                  "{} writes targets the pack asked to be scaled, so they cannot share a pass with the game's own target and the game keeps its own shader for the rain and the snow",
                  servedBy
               );
            return null;
         } else {
            return pass.attachments();
         }
      }
   }

   @Override
   Collection<WeatherProgram> programs() {
      return this.programs.values();
   }

   @Override
   void rotate() {
      this.drawing = null;
      this.descriptor = null;
      if (this.read) {
         this.programs.values().forEach(FamilyProgram::rotate);
      }
   }

   @Override
   void release() {
      this.programs.values().forEach(FamilyProgram::release);
      this.programs.clear();
      this.drawing = null;
      this.descriptor = null;
      this.refused.clear();
      this.read = false;
   }

   static {
      put(new WeatherDraw.Element(GamePipelines.weather(), "weather", RenderStage.RAIN_SNOW));
      RenderPipeline depthWrite = GamePipelines.weatherDepthWrite();
      if (depthWrite != null) {
         put(new WeatherDraw.Element(depthWrite, "weather_depth", RenderStage.RAIN_SNOW));
      }
   }

   record Element(RenderPipeline pipeline, String element, RenderStage stage) {
      private PackProgram.GeometryElement asked() {
         return new PackProgram.GeometryElement(this.element, "gbuffers_weather", WeatherDraw.CUTOUT, VertexInputs.PARTICLE, false);
      }
   }
}
