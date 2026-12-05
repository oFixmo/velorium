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
import dev.velorium.pack.program.TerrainPass;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.source.ShadowCasters;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.pack.target.TargetPlan;
import dev.velorium.render.timing.PassTimings;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class TerrainDraw {
   private static final List<TerrainPass> OPAQUE = List.of(TerrainPass.SOLID, TerrainPass.CUTOUT);
   private static volatile boolean wanted;
   private static volatile boolean shadowWanted;
   private static boolean shadowing;
   private static volatile List<String> carried = List.of();
   private final PackChain owner;
   private final Path packPath;
   private final String place;
   private final PackValues values;
   private final int load;
   private final ChainPlan plan;
   private final TargetPlan chainTargets;
   private final boolean chainRuns;
   private final ColorTargets targets;
   private Map<TerrainPass, PackProgram.Loaded> loaded = Map.of();
   private boolean shadowVoxelises;
   private List<String> declares = List.of();
   private Map<TerrainPass, TerrainProgram> programs = Map.of();
   private RenderPipeline lastBound;
   private TerrainProgram lastOwner;
   private boolean read;
   private static final ShadowCasters DEFAULT_CASTERS = ShadowCasters.DEFAULT;

   TerrainDraw(
      PackChain owner,
      Path packPath,
      String place,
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
      this.values = values;
      this.load = load;
      this.plan = plan;
      this.chainTargets = chainTargets;
      this.chainRuns = chainRuns;
      this.targets = targets;
   }

   static void wanted(boolean asked) {
      if (!asked) {
         carries(List.of());
         FaceShading.none();
      }

      if (wanted != asked) {
         wanted = asked;
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.level != null) {
            Velorium.logger()
               .info(
                  "The pack's own terrain program is {} now, and the chunk mesh carries what it reads only while it does, so the sections are all built again",
                  asked ? "wanted" : "no longer wanted"
               );
            minecraft.levelExtractor.allChanged();
         }
      }
   }

   void read(OpenedPack pack) {
      if (wanted) {
         try {
            PackProgram.Terrain read = TerrainProgram.read(pack, this.place, this.values);
            this.loaded = read.programs();
            this.declares = read.carried();
            this.shadowVoxelises = this.loaded
               .entrySet()
               .stream()
               .filter(entry -> entry.getKey().shadow())
               .map(Entry::getValue)
               .anyMatch(PackProgram.Loaded::voxelises);
         } catch (RuntimeException | IOException var3) {
            wanted = false;
            FaceShading.none();
            Velorium.logger()
               .error("Could not read the terrain programs of " + this.packPath.getFileName() + ", so the world keeps the game's own shader", var3);
         }

         carries(this.declares);
      }
   }

   private static void carries(List<String> asked) {
      if (!carried.equals(asked)) {
         carried = List.copyOf(asked);
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.level != null) {
            Velorium.logger().info("The chunk mesh carries {} now, so the sections are all built again", carried);
            minecraft.levelExtractor.allChanged();
         }
      }
   }

   public static List<String> carried() {
      return carried;
   }

   static void shadowWanted(boolean asked) {
      shadowWanted = asked;
   }

   public static void shadowStageFailed(RuntimeException e) {
      shadowWanted = false;
      Velorium.logger()
         .error("Velorium stopped drawing the shadow map after an error in the stage, so every shadowtex lookup of the pack reads the far plane", e);
      TerrainDraw self = PackChain.terrain();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (self != null && device != null) {
         try {
            self.targets.shadow().clear(device.createCommandEncoder());
         } catch (GpuDeviceLossException var4) {
            throw var4;
         } catch (RuntimeException var5) {
            Velorium.logger()
               .error("The shadow map could not be emptied either, so what the pack reads as a shadow is whatever the frame that failed left in it", var5);
         }
      }
   }

   public static ShadowCasters shadowCasters() {
      TerrainDraw self = PackChain.terrain();
      return self == null ? DEFAULT_CASTERS : self.values.shadowCasters();
   }

   public static float entityShadowDistance() {
      TerrainDraw self = PackChain.terrain();
      return self == null ? -1.0F : self.values.entityShadowDistance(PackChoice.shadowDistance(), renderDistanceChunks());
   }

   public static float shadowRenderDistance() {
      TerrainDraw self = PackChain.terrain();
      return self == null ? -1.0F : self.values.shadowRenderDistance(PackChoice.shadowDistance(), renderDistanceChunks());
   }

   public static int shadowDistanceChunks() {
      return forcedShadowDistanceChunks().orElseGet(PackChoice::shadowDistance);
   }

   public static OptionalInt forcedShadowDistanceChunks() {
      TerrainDraw self = PackChain.terrain();
      return self == null ? OptionalInt.empty() : self.values.forcedShadowRenderDistanceChunks();
   }

   private static int renderDistanceChunks() {
      Minecraft minecraft = Minecraft.getInstance();
      return minecraft == null ? 0 : minecraft.options.getEffectiveRenderDistance();
   }

   static boolean shadowsAsked() {
      return wanted && shadowWanted;
   }

   public static boolean shadows() {
      return wanted && shadowWanted && PackChain.terrain() != null;
   }

   public static boolean shadowAmortisable() {
      TerrainDraw self = PackChain.terrain();
      return self != null && !self.shadowVoxelises;
   }

   public static boolean shadowMapServed() {
      TerrainDraw self = PackChain.terrain();
      return self != null && shadows() && self.shadowsServed();
   }

   public static void keepShadowMap() {
      TerrainDraw self = PackChain.terrain();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (self != null && device != null) {
         self.targets.shadow().keep(device.createCommandEncoder());
      }
   }

   public static boolean shadowMapKept() {
      TerrainDraw self = PackChain.terrain();
      return self != null && self.targets.shadow().hasKept();
   }

   public static void copyShadowDepth() {
      TerrainDraw self = PackChain.terrain();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (self != null && device != null && self.owner.mayReadShadowWithoutTranslucents()) {
         self.targets.shadow().copyWithoutTranslucents(device.createCommandEncoder());
      }
   }

   public static void mipShadowMap() {
      TerrainDraw self = PackChain.terrain();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (self != null && device != null) {
         self.targets.shadow().generateMipmaps(device.createCommandEncoder());
      }
   }

   public static boolean openShadowStage() {
      TerrainDraw self = PackChain.terrain();
      GpuDevice device = RenderSystem.tryGetDevice();
      if (self != null && device != null) {
         ShadowTargets shadow = self.targets.shadow();
         if (!shadows() || !self.shadowsServed() || shadowDistanceChunks() == 0) {
            shadow.clear(device.createCommandEncoder());
            return false;
         } else if (!shadow.ensure()) {
            return false;
         } else {
            if (!ShadowAmortisation.drawTerrainThisFrame() && shadow.hasKept()) {
               shadow.restore(device.createCommandEncoder());
            } else {
               shadow.defer();
            }

            if (!self.shadowsPrepared(device)) {
               shadow.flushPending(device.createCommandEncoder());
               return false;
            } else {
               return shadow.depth() != null;
            }
         }
      } else {
         return false;
      }
   }

   private boolean shadowsPrepared(GpuDevice device) {
      for (TerrainPass pass : TerrainPass.values()) {
         if (pass.shadow()) {
            TerrainProgram program = this.programs.get(pass);

            try {
               if (program.prepare(device, null) == null) {
                  Velorium.logger()
                     .warn(
                        "{} refused to prepare, so the shadow stage does not open: with nothing of ours to hand the renderer, the pass it opens for itself is the game's own target and the stage would paint the world over the finished image",
                        program.path()
                     );
                  return false;
               }
            } catch (GpuDeviceLossException var8) {
               throw var8;
            } catch (RuntimeException var9) {
               shadowWanted = false;
               Velorium.logger().error("Velorium stopped drawing the shadow map after an error in " + program.path(), var9);
               return false;
            }
         }
      }

      return true;
   }

   private boolean shadowsServed() {
      for (TerrainPass pass : TerrainPass.values()) {
         if (pass.shadow()) {
            TerrainProgram program = this.programs.get(pass);
            if (program == null || !program.servable()) {
               return false;
            }
         }
      }

      return true;
   }

   public static void shadowPass(Runnable draw) {
      TerrainDraw self = PackChain.terrain();
      if (self != null && shadows() && self.targets.shadow().depth() != null) {
         shadowing = true;

         try {
            draw.run();
         } finally {
            shadowing = false;
         }
      }
   }

   public static Matrix4f shadowFrustum(Matrix4f dest) {
      TerrainDraw self = PackChain.terrain();
      return self == null ? null : self.values.shadowFrustum(dest);
   }

   public static ShadowCullPlan shadowCullPlan(Vector3f light, Matrix4f camera) {
      TerrainDraw self = PackChain.terrain();
      return self == null ? null : self.values.shadowCullPlan(PackChoice.shadowDistance(), renderDistanceChunks(), light, camera, self.voxelisesShadow());
   }

   private boolean voxelisesShadow() {
      return this.shadowVoxelises;
   }

   public static boolean drawnShadowPair(Matrix4f modelView, Matrix4f projection) {
      TerrainDraw self = PackChain.terrain();
      if (self == null) {
         return false;
      } else {
         self.values.drawnShadowPair(modelView, projection);
         return true;
      }
   }

   public static boolean drawingShadow() {
      return shadowing;
   }

   private static TerrainPass drawn(TerrainPass pass) {
      return shadowing ? pass.inShadow() : pass;
   }

   public static boolean asked() {
      return wanted;
   }

   public static TerrainDraw.Mask opaqueMask() {
      TerrainDraw draw = PackChain.terrain();
      if (draw == null || !wanted) {
         return TerrainDraw.Mask.ABSENT;
      } else if (!draw.read) {
         return TerrainDraw.Mask.UNREAD;
      } else {
         for (TerrainPass pass : OPAQUE) {
            TerrainProgram program = draw.programs.get(pass);
            if (program == null || !program.covers()) {
               return TerrainDraw.Mask.ABSENT;
            }
         }

         return TerrainDraw.Mask.WRITTEN;
      }
   }

   public static RenderPipeline pipeline(TerrainPass pass, VertexFormat format, GpuTextureView atlas) {
      TerrainDraw draw = PackChain.terrain();
      TerrainPass drawn = drawn(pass);
      if (draw != null && wanted && drawn != null) {
         try {
            return draw.prepare(drawn, format, atlas);
         } catch (GpuDeviceLossException var6) {
            throw var6;
         } catch (RuntimeException var7) {
            wanted = false;
            FaceShading.none();
            Velorium.logger().error("Velorium stopped drawing the terrain after an error", var7);
            return null;
         }
      } else {
         return null;
      }
   }

   public static void sampler(GpuSampler game) {
      TerrainDraw draw = PackChain.terrain();
      if (draw != null) {
         GpuSampler ours = LegacyTerrainFilter.armed() ? null : TerrainSampler.get();
         GpuSampler bound = ours == null ? game : ours;
         draw.programs.values().forEach(program -> program.sampler(bound));
      }
   }

   public static void bind(RenderPass pass, RenderPipeline bound) {
      TerrainDraw draw = PackChain.terrain();
      if (draw != null) {
         TerrainProgram program = draw.owner(bound);
         if (program != null) {
            program.bind(pass);
         }
      }
   }

   private TerrainProgram owner(RenderPipeline bound) {
      if (this.lastBound == bound && !PassTimings.keepRedoneWork()) {
         return this.lastOwner;
      } else {
         PassTimings.censusProgramWalk();
         this.lastBound = bound;
         this.lastOwner = null;

         for (TerrainProgram program : this.programs.values()) {
            if (program.owns(bound)) {
               this.lastOwner = program;
               break;
            }
         }

         return this.lastOwner;
      }
   }

   public static RenderPassDescriptor descriptor(TerrainPass pass, GpuTextureView colour, GpuTextureView depth) {
      TerrainDraw draw = PackChain.terrain();
      TerrainPass drawn = drawn(pass);
      if (draw == null || !wanted || drawn == null) {
         return null;
      } else if (!shadowing && !draw.shown()) {
         return null;
      } else {
         TerrainProgram program = draw.programs.get(drawn);
         return program == null ? null : program.descriptor(colour, depth);
      }
   }

   private boolean shown() {
      return !this.chainRuns || this.owner.drawable();
   }

   private RenderPipeline prepare(TerrainPass pass, VertexFormat format, GpuTextureView atlas) {
      if (!this.read) {
         this.read = true;
         if (!this.loaded.isEmpty() && !TerrainProgram.carries(format, this.declares)) {
            this.owner.putAway("the chunk mesh does not carry what a terrain program reads");
            return null;
         }

         this.programs = TerrainProgram.build(this.loaded, this.values, this.load, format, this.plan, this.chainTargets, this.chainRuns, this.targets);
         this.lastBound = null;
         this.lastOwner = null;
      }

      TerrainProgram program = this.programs.get(pass);
      if (program == null) {
         return null;
      } else {
         GpuDevice device = RenderSystem.tryGetDevice();
         if (device == null) {
            return null;
         } else if (!program.compile(device)) {
            return null;
         } else {
            if (!shadowing) {
               this.owner.beginFrame();
               if (!this.owner.openTargets(device)) {
                  return null;
               }

               if (!this.shown()) {
                  return null;
               }
            }

            return program.prepare(device, atlas);
         }
      }
   }

   Collection<TerrainProgram> programs() {
      return this.programs.values();
   }

   void rotate() {
      this.programs.values().forEach(FamilyProgram::rotate);
   }

   void release() {
      this.programs.values().forEach(FamilyProgram::release);
      this.lastBound = null;
      this.lastOwner = null;
   }

   public static enum Mask {
      UNREAD,
      WRITTEN,
      ABSENT;
   }
}
