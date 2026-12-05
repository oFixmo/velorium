package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.glsl.PackProgram;
import dev.velorium.pack.model.TargetSize;
import dev.velorium.pack.option.OptionValue;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.source.ShaderProperties;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class CloudDraw extends FamilyDraw {
   private static volatile boolean wanted;
   private static final String PROGRAM = "gbuffers_clouds";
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
   private final Map<Boolean, CloudProgram> programs = new LinkedHashMap<>();
   private volatile boolean read;
   private volatile boolean announced;
   private CloudProgram drawing;

   CloudDraw(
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

   public static Optional<ShaderProperties.CloudSetting> setting() {
      CloudDraw draw = PackChain.clouds();
      if (draw != null && wanted) {
         ShaderProperties.CloudSetting asked = draw.values.skyElements().clouds();
         draw.announce(asked);
         return asked == ShaderProperties.CloudSetting.DEFAULT ? Optional.empty() : Optional.of(asked);
      } else {
         return Optional.empty();
      }
   }

   private void announce(ShaderProperties.CloudSetting asked) {
      if (!this.announced) {
         this.announced = true;
         if (asked == ShaderProperties.CloudSetting.DEFAULT) {
            Velorium.logger()
               .info(
                  "{} asks nothing of the cloud setting, so the player's own stands and the game opens the pass this engine draws in",
                  this.packPath.getFileName()
               );
         } else {
            Velorium.logger()
               .info(
                  "{} asks for clouds={}, so the player's own setting is overruled. Off is a pack saying it draws its own elsewhere, and the game then opens no cloud pass at all: nothing of this engine runs and nothing else would say so",
                  this.packPath.getFileName(),
                  asked.name().toLowerCase(Locale.ROOT)
               );
         }
      }
   }

   public static RenderPipeline pipeline(boolean fancy) {
      CloudDraw draw = PackChain.clouds();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (draw != null && wanted && device != null) {
         try {
            return draw.prepare(device, fancy);
         } catch (GpuDeviceLossException var4) {
            throw var4;
         } catch (RuntimeException var5) {
            wanted = false;
            Velorium.logger().error("Velorium stopped drawing the clouds after an error", var5);
            return null;
         }
      } else {
         return null;
      }
   }

   public static RenderPassDescriptor descriptor(GpuTextureView colour, GpuTextureView depth) {
      CloudDraw draw = PackChain.clouds();
      return draw != null && draw.drawing != null ? draw.drawing.descriptor(colour, depth) : null;
   }

   public static void bind(RenderPass pass, RenderPipeline bound) {
      CloudDraw draw = PackChain.clouds();
      if (draw != null && draw.drawing != null && draw.drawing.owns(bound)) {
         draw.drawing.bind(pass);
      }
   }

   private boolean shown() {
      return !this.chainRuns || this.owner.drawable();
   }

   private void read(OpenedPack shared) {
      try {
         Optional<PackProgram.Loaded> loaded = shared != null
            ? PackProgram.loadClouds(shared, this.place)
            : PackProgram.loadClouds(this.packPath, this.place, this.chosen, this.profile);
         if (!loaded.isEmpty()) {
            List<ChainPlan.Attachment> writes = this.writes();
            this.programs
               .put(Boolean.TRUE, CloudProgram.of(loaded.get(), true, this.values, this.load, writes, this.chainTargets, this.targets, this.chainRuns));
            this.programs
               .put(Boolean.FALSE, CloudProgram.of(loaded.get(), false, this.values, this.load, writes, this.chainTargets, this.targets, this.chainRuns));
            if (writes.isEmpty()) {
               Velorium.logger()
                  .info(
                     "{} has nowhere of its own for its clouds, so they keep the game's target and the full screen layer brings them across",
                     this.packPath.getFileName()
                  );
            }

            return;
         }

         Velorium.logger()
            .info(
               "{} serves nothing in {} for its clouds, so the game keeps its own", this.packPath.getFileName(), this.place.isEmpty() ? "its root" : this.place
            );
      } catch (RuntimeException | IOException var7) {
         Velorium.logger().error("Could not prepare the cloud program of " + this.packPath.getFileName() + ", so the game keeps its own clouds", var7);
         return;
      } finally {
         this.read = true;
      }
   }

   private List<ChainPlan.Attachment> writes() {
      return this.plan.sky("gbuffers_clouds").filter(clouds -> {
         if (clouds.size().equals(TargetSize.ofScreen())) {
            return true;
         } else {
            Velorium.logger().warn("{} writes targets the pack asked to be scaled, so its clouds keep the game's own target", clouds.program());
            return false;
         }
      }).map(ChainPlan.Pass::attachments).orElse(List.of());
   }

   private RenderPipeline prepare(GpuDevice device, boolean fancy) {
      if (!this.read) {
         return null;
      } else {
         CloudProgram program = this.programs.get(fancy);
         this.drawing = program;
         if (program == null) {
            return null;
         } else {
            this.owner.beginFrame();
            if (!this.owner.openTargets(device)) {
               return null;
            } else {
               return !this.shown() ? null : program.prepare(device);
            }
         }
      }
   }

   @Override
   Collection<CloudProgram> programs() {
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
      this.drawing = null;
      this.read = false;
   }
}
