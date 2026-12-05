package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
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
import net.minecraft.client.renderer.RenderPipelines;

public final class ParticleDraw extends FamilyDraw {
   private static volatile boolean wanted;
   private static final AlphaTest CUTOUT = AlphaTest.ONE_TENTH;
   private static final Map<Boolean, ParticleDraw.Element> ELEMENTS = new LinkedHashMap<>();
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
   private final Map<String, ParticleProgram> programs = new LinkedHashMap<>();
   private volatile boolean read;
   private final Set<String> refused = new LinkedHashSet<>();
   private final Set<RenderPipeline> foreign = new LinkedHashSet<>();
   private static final String ATLAS_SAMPLER = "Sampler0";
   private ParticleProgram drawing;
   private RenderPipeline standsIn;
   private RenderPipeline bound;
   private RenderPass pass;
   private boolean binding;
   private boolean handedOurs;
   private RenderPassDescriptor descriptor;

   ParticleDraw(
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

   public static RenderPipeline group(boolean translucent, GpuTextureView colour, GpuTextureView depth) {
      ParticleDraw draw = PackChain.particles();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (draw != null && wanted && device != null) {
         try {
            return draw.prepare(device, ELEMENTS.get(translucent), colour, depth);
         } catch (GpuDeviceLossException var6) {
            throw var6;
         } catch (RuntimeException var7) {
            wanted = false;
            Velorium.logger().error("Velorium stopped drawing the particles after an error", var7);
            return null;
         }
      } else {
         return null;
      }
   }

   public static RenderPassDescriptor descriptor() {
      ParticleDraw draw = PackChain.particles();
      return draw == null ? null : draw.descriptor;
   }

   public static void opened(RenderPass pass) {
      ParticleDraw draw = PackChain.particles();
      if (draw != null && draw.drawing != null) {
         draw.pass = pass;
      }
   }

   public static RenderPipeline pipeline(RenderPass pass, RenderPipeline game) {
      ParticleDraw draw = PackChain.particles();
      if (draw != null && draw.drawing != null && draw.bound != null && pass == draw.pass) {
         draw.handedOurs = true;
         if (game == draw.bound) {
            return game;
         } else if (draw.standsIn == game) {
            return draw.bound;
         } else if (draw.descriptor == null) {
            draw.handedOurs = false;
            return game;
         } else {
            GpuDevice device = RenderSystem.tryGetDevice();
            VertexFormat layout = game.getVertexFormatBinding(0);
            RenderPipeline reshaped = device != null && layout != null ? draw.drawing.reshape(device, layout) : null;
            if (draw.foreign.add(game)) {
               if (reshaped != null) {
                  Velorium.logger()
                     .warn(
                        "A particle draw asked for {}, which is neither of the two pipelines the game draws its own quad particles with, inside a group whose pass this engine had already opened over the pack's own colour targets, where a pipeline carrying one colour state is refused by name. It takes the pack's particle program over the caller's own vertex layout, which is where Iris lands for the callers that register such pipelines against its particle programs",
                        game.getLocation()
                     );
               } else {
                  Velorium.logger()
                     .warn(
                        "A particle draw asked for {}, which is neither of the two pipelines the game draws its own quad particles with, inside a group whose pass this engine had already opened over the pack's own colour targets, where a pipeline carrying one colour state is refused by name. The pack's particle program could not be rebuilt over the caller's own vertex layout, so it is bound as built and reads that mesh through its own",
                        game.getLocation()
                     );
               }
            }

            return reshaped == null ? draw.bound : reshaped;
         }
      } else {
         return game;
      }
   }

   public static void texture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
      ParticleDraw draw = PackChain.particles();
      if (draw != null && draw.drawing != null && draw.bound != null && draw.handedOurs && pass == draw.pass && !draw.binding && "Sampler0".equals(name)) {
         draw.binding = true;

         try {
            draw.drawing.texture(view, sampler);
            draw.drawing.bind(pass);
         } finally {
            draw.binding = false;
         }
      }
   }

   public static void endGroup() {
      ParticleDraw draw = PackChain.particles();
      if (draw != null) {
         draw.forget();
      }
   }

   private void forget() {
      this.drawing = null;
      this.standsIn = null;
      this.bound = null;
      this.pass = null;
      this.descriptor = null;
      this.handedOurs = false;
   }

   private boolean shown() {
      return !this.chainRuns || this.owner.drawable();
   }

   private RenderPipeline prepare(GpuDevice device, ParticleDraw.Element element, GpuTextureView colour, GpuTextureView depth) {
      if (!this.read) {
         return null;
      } else {
         this.forget();
         ParticleProgram program = this.programs.get(element.element());
         if (program == null) {
            return null;
         } else if (element.afterDeferred() && GameRender.particlesApart()) {
            return this.refuse(
               "fabulous",
               "the game's improved transparency is on, so it draws its translucent particles into a target of its own that it composes afterwards, and the pack's colour targets cannot be attached beside it. This engine turns that option off when the pack is loaded, as Iris does when shaders are enabled, so reaching this line means it was turned back on afterwards. Turning it off again gives that half back to the pack"
            );
         } else {
            this.owner.beginFrame();
            if (this.owner.openTargets(device) && this.shown()) {
               RenderPipeline pipeline = program.prepare(device);
               if (pipeline == null) {
                  return this.refuse(
                     "prepare:" + element.element(),
                     "the "
                        + element.element()
                        + " program refused to prepare, which it says on its own line above. That is settled for as long as this pack is loaded, so it paints steadily rather than as a flicker"
                  );
               } else {
                  RenderPassDescriptor pass = program.descriptor(colour, depth);
                  if (pass == null && !program.plain()) {
                     return this.refuse(
                        "unallocated:" + element.element(),
                        "one of the pack's colour targets had no image yet on some frame, so the pass this half wanted could not be built then. That comes and goes with the frame rather than lasting"
                     );
                  } else {
                     this.drawing = program;
                     this.standsIn = element.pipeline();
                     this.bound = pipeline;
                     this.descriptor = pass;
                     return pipeline;
                  }
               }
            } else {
               return null;
            }
         }
      }
   }

   private RenderPipeline refuse(String reason, String why) {
      if (this.refused.add(reason)) {
         Velorium.logger().warn("A group of particles went back to the game's own shader because {}", why);
      }

      return null;
   }

   private void read(OpenedPack shared) {
      try {
         List<PackProgram.GeometryElement> asked = ELEMENTS.values().stream().map(ParticleDraw.Element::asked).toList();
         Map<String, PackProgram.Loaded> loaded = shared != null
            ? PackProgram.loadGeometry(shared, this.place, asked)
            : PackProgram.loadGeometry(this.packPath, this.place, asked, this.chosen, this.profile);
         if (!loaded.isEmpty()) {
            this.announceOrdering();

            for (ParticleDraw.Element element : ELEMENTS.values()) {
               PackProgram.Loaded one = loaded.get(element.element());
               if (one == null) {
                  Velorium.logger()
                     .info(
                        "{} serves nothing in {} for the {} particles, so the game keeps its own shader for that half",
                        new Object[]{
                           this.packPath.getFileName(), this.place.isEmpty() ? "its root" : this.place, element.afterDeferred() ? "translucent" : "opaque"
                        }
                     );
               } else {
                  List<ChainPlan.Attachment> writes = this.writes(element, one);
                  if (writes != null) {
                     this.programs
                        .put(
                           element.element(), ParticleProgram.of(one, element, this.values, this.load, writes, this.chainTargets, this.targets, this.chainRuns)
                        );
                  }
               }
            }

            return;
         }

         Velorium.logger()
            .info(
               "{} serves nothing in {} for the particles, so the game keeps its own shader for them",
               this.packPath.getFileName(),
               this.place.isEmpty() ? "its root" : this.place
            );
      } catch (RuntimeException | IOException var11) {
         Velorium.logger()
            .error("Could not prepare the particle programs of " + this.packPath.getFileName() + ", so the game keeps its own shader for them", var11);
         return;
      } finally {
         this.read = true;
      }
   }

   private void announceOrdering() {
      this.values
         .particleOrdering()
         .filter(ordering -> !ordering.equalsIgnoreCase("mixed"))
         .ifPresent(
            ordering -> Velorium.logger()
               .info(
                  "{} asks for particles.ordering={}, and this engine draws them where the game does: the opaque ones before the deferred stage and the translucent ones after the world's water, which is what mixed names. Iris reads the word and moves nothing either",
                  this.packPath.getFileName(),
                  ordering
               )
         );
   }

   private List<ChainPlan.Attachment> writes(ParticleDraw.Element element, PackProgram.Loaded loaded) {
      String servedBy = loaded.path().substring(loaded.path().lastIndexOf(47) + 1);
      Optional<ChainPlan.Pass> geometry = this.plan.geometryOf(servedBy, element.afterDeferred());
      if (geometry.isEmpty()) {
         return List.of();
      } else {
         ChainPlan.Pass pass = geometry.get();
         if (!pass.size().equals(TargetSize.ofScreen())) {
            Velorium.logger()
               .warn(
                  "{} writes targets the pack asked to be scaled, so they cannot share a pass with the game's own target and the game keeps its own shader for the {} particles",
                  servedBy,
                  element.afterDeferred() ? "translucent" : "opaque"
               );
            return null;
         } else {
            return pass.attachments();
         }
      }
   }

   @Override
   Collection<ParticleProgram> programs() {
      return this.programs.values();
   }

   @Override
   void rotate() {
      this.forget();
      if (this.read) {
         this.programs.values().forEach(FamilyProgram::rotate);
      }
   }

   @Override
   void release() {
      this.forget();
      this.programs.values().forEach(FamilyProgram::release);
      this.programs.clear();
      this.refused.clear();
      this.foreign.clear();
      this.read = false;
   }

   static {
      ELEMENTS.put(false, new ParticleDraw.Element(RenderPipelines.OPAQUE_PARTICLE, "particles", "gbuffers_particles", false));
      ELEMENTS.put(true, new ParticleDraw.Element(RenderPipelines.TRANSLUCENT_PARTICLE, "particles_translucent", "gbuffers_particles_translucent", true));
   }

   record Element(RenderPipeline pipeline, String element, String program, boolean afterDeferred) {
      private PackProgram.GeometryElement asked() {
         return new PackProgram.GeometryElement(this.element, this.program, ParticleDraw.CUTOUT, VertexInputs.PARTICLE, !this.afterDeferred);
      }

      RenderStage stage() {
         return RenderStage.PARTICLES;
      }
   }
}
