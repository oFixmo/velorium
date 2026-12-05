package dev.velorium.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

public final class GameRender {
   @Nullable
   private static GpuTextureView featuresColour;
   @Nullable
   private static GpuTextureView featuresDepth;

   private GameRender() {
   }

   public static boolean redirectsFeatures() {
      return true;
   }

   public static void redirectFeatures(GpuTextureView colour, GpuTextureView depth) {
      featuresColour = colour;
      featuresDepth = depth;
   }

   public static void endFeatureRedirect() {
      featuresColour = null;
      featuresDepth = null;
   }

   @Nullable
   public static RenderPass featuresPass() {
      GpuTextureView colour = featuresColour;
      GpuTextureView depth = featuresDepth;
      if (colour == null) {
         return null;
      } else {
         CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
         Supplier<String> label = () -> "Velorium translucent features";
         RenderPass pass = LevelPass.open(
            encoder.createRenderPass(label, colour, Optional.empty(), depth, OptionalDouble.empty()),
            colour,
            depth,
            () -> encoder.createRenderPass(label, colour, Optional.empty(), depth, OptionalDouble.empty())
         );
         RenderSystem.bindDefaultUniforms(pass);
         return pass;
      }
   }

   public static boolean drawsOnMainTarget(PreparedRenderType prepared) {
      Minecraft minecraft = Minecraft.getInstance();
      return minecraft != null && (!minecraft.gameRenderer.useImprovedTransparency() || prepared.oitPipelineSet() == null);
   }

   public static String drawTargetName(PreparedRenderType prepared) {
      return "the order independent transparency targets";
   }

   public static GpuTextureView drawColour(PreparedRenderType prepared) {
      GpuTextureView redirected = featuresColour;
      return redirected != null ? redirected : Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTextureView();
   }

   @Nullable
   public static GpuTextureView drawDepth(PreparedRenderType prepared) {
      GpuTextureView redirected = featuresDepth;
      if (redirected != null) {
         return redirected;
      } else {
         RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
         return GraphicsApi.hasDepth(main) ? main.getDepthTextureView() : null;
      }
   }

   public static void renderAllFeatures(FeatureRenderDispatcher dispatcher, SubmitNodeStorage submits, Supplier<String> label) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      GpuTextureView colour = main.getColorTextureView();
      GpuTextureView depth = main.getDepthTextureView();
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      PreparedFrame frame = dispatcher.prepareFrame(submits);

      try {
         RenderPass pass = LevelPass.open(
            encoder.createRenderPass(label, colour, Optional.empty(), depth, OptionalDouble.empty()),
            colour,
            depth,
            () -> encoder.createRenderPass(label, colour, Optional.empty(), depth, OptionalDouble.empty())
         );

         try {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass, frame);
         } catch (Throwable var13) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var12) {
                  var13.addSuppressed(var12);
               }
            }

            throw var13;
         }

         if (pass != null) {
            pass.close();
         }
      } catch (Throwable var14) {
         if (frame != null) {
            try {
               frame.close();
            } catch (Throwable var11) {
               var14.addSuppressed(var11);
            }
         }

         throw var14;
      }

      if (frame != null) {
         frame.close();
      }
   }

   public static void submitHands(GameRenderer gameRenderer, float partialTicks, PoseStack pose, SubmitNodeCollector into, LocalPlayer player, int light) {
      PlayerRenderState state = gameRenderer.gameRenderState().levelRenderState.playerRenderState;
      if (state.hasPlayer) {
         gameRenderer.firstPersonHandsAndItemsRenderer.submitHandsWithItems(partialTicks, pose, into, state, state.firstPersonHandsAndItems);
      }
   }

   public static void extractCamera(Camera camera, CameraRenderState into, DeltaTracker delta) {
      camera.extractRenderState(into, delta);
   }

   public static boolean shouldRender(EntityRenderDispatcher entities, Entity entity, Frustum frustum, Vec3 at, float partialTicks) {
      return entities.shouldRender(entity, frustum, at.x, at.y, at.z, partialTicks);
   }

   public static boolean sectionShown(LevelRenderer level, BlockPos block) {
      long fade = Util.toMillis((Double)Minecraft.getInstance().options.chunkSectionFadeInTime().get());
      return level.isSectionCompiledAndVisible(block, fade);
   }

   public static int skyColor(Camera camera, float partialTick) {
      Vector3fc colour = (Vector3fc)camera.attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partialTick);
      return ARGB.color(255, channel(colour.x()), channel(colour.y()), channel(colour.z()));
   }

   private static int channel(float value) {
      return Mth.clamp(Math.round(value * 255.0F), 0, 255);
   }

   public static boolean particlesApart() {
      return Minecraft.getInstance().gameRenderer.useImprovedTransparency();
   }

   public static boolean weatherApart() {
      return Minecraft.getInstance().gameRenderer.useImprovedTransparency();
   }
}
