package dev.velorium.platform;

import dev.velorium.HostReport;
import dev.velorium.Velorium;
import dev.velorium.cache.ModuleCache;
import dev.velorium.glsl.TranslationCache;
import dev.velorium.render.EntityDraw;
import dev.velorium.render.GraphicsApi;
import dev.velorium.render.HandDraw;
import dev.velorium.render.PackChain;
import dev.velorium.render.PackChoice;
import dev.velorium.render.RenderScale;
import dev.velorium.render.ShadowGeometry;
import dev.velorium.render.TerrainDraw;
import dev.velorium.render.TerrainSampler;
import dev.velorium.render.pbr.PbrAtlases;
import dev.velorium.render.pbr.PbrTextures;
import dev.velorium.screen.SettingsKey;
import dev.velorium.sodium.EntityMeshSerializer;
import dev.velorium.sodium.ShadowTerrain;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

public final class EngineStages {
   private EngineStages() {
   }

   public static void clientSetup() {
      Velorium.logger()
         .info("Client setup reached on the {} backend, Sodium is {}", HostReport.backend(), Velorium.platform().isModLoaded("sodium") ? "present" : "missing");
      HostReport.say(Velorium.platform().gameDirectory());
      EntityMeshSerializer.register();
      openTranslationCache();
      PackChoice.load(Velorium.platform().gameDirectory());
   }

   private static void openTranslationCache() {
      TranslationCache.install(Velorium.platform().gameDirectory().resolve("velorium"), Velorium.cacheEdition(), Velorium.cacheEditionFamily());
      if (!TranslationCache.installed()) {
         Velorium.logger().warn("No translation cache this run, so every pack load translates from scratch: {}", TranslationCache.problem());
      }
   }

   public static void clientTickStart() {
      SettingsKey.beforeTick();
   }

   public static void clientTick() {
      SettingsKey.poll();
      HostReport.sayInWorld();
      ModuleCache.say();
   }

   public static void frameGraphSetup(Matrix4fc modelView, Vec3 cameraPosition) {
      if (!HostReport.otherBackend()) {
         PbrTextures.load();
         PackChain.drawBegins();
         if (TerrainDraw.shadows()) {
            shadowStage(modelView, cameraPosition);
         }

         PackChain.drawPrepares();
      }
   }

   private static void shadowStage(Matrix4fc modelView, Vec3 cameraPosition) {
      ShadowTerrain.capture(modelView, cameraPosition);
      PackChain.dispatchShadowCompute();
   }

   public static void afterOpaqueBlocks() {
      if (!HostReport.otherBackend()) {
         EntityDraw.opaqueFeatures(true);
      }
   }

   public static void afterOpaqueFeatures() {
      if (!HostReport.otherBackend()) {
         EntityDraw.opaqueFeatures(false);
         GraphicsApi.suspendLevelPass();
         PackChain.takeDistantDepth();
         PackChain.markPreHandDepth();
         HandDraw.drawSolid();
         PackChain.drawBeforeTranslucents();
         PackChain.openFeatures();
         EntityDraw.translucentFeatures(true);
      }
   }

   public static void afterTranslucentFeatures() {
      if (!HostReport.otherBackend()) {
         EntityDraw.translucentFeatures(false);
         GraphicsApi.suspendLevelPass();
         PackChain.closeFeatures();
         PackChain.takeReadCopies();
      }
   }

   public static void afterLevel() {
      if (!HostReport.otherBackend()) {
         HandDraw.drawTranslucent();
         PackChain.draw();
         ShadowTerrain.draw();
      }
   }

   public static void leaveWorld() {
      PackChain.leaveWorld();
   }

   public static void closeClient() {
      PackChain.close();
      HandDraw.close();
      ShadowGeometry.close();
      RenderScale.close();
      TerrainSampler.release();
      PbrAtlases.close();
      PbrTextures.close();
   }
}
