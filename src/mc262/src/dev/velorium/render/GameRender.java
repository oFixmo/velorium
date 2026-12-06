package dev.velorium.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTextureView;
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
      // 26.2 has no order-independent transparency, so features always draw
      // on the main target here.
      return Minecraft.getInstance() != null;
   }

   public static String drawTargetName(PreparedRenderType prepared) {
      return "the main target";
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
      // 26.2 form: the dispatcher prepares and executes its phases from the
      // submit storage itself — there is no pass to hand it. The passes the
      // feature renderers create go through the command encoder, where the
      // level-pass suspension already happens.
      dispatcher.renderAllFeatures(submits);
   }

   public static void submitHands(GameRenderer gameRenderer, float partialTicks, PoseStack pose, SubmitNodeCollector into, LocalPlayer player, int light) {
      gameRenderer.itemInHandRenderer.submitHandsWithItems(partialTicks, pose, into, player, light);
   }

   public static void extractCamera(Camera camera, CameraRenderState into, DeltaTracker delta) {
      camera.extractRenderState(into, delta.getGameTimeDeltaPartialTick(false));
   }

   public static boolean shouldRender(EntityRenderDispatcher entities, Entity entity, Frustum frustum, Vec3 at, float partialTicks) {
      return entities.shouldRender(entity, frustum, at.x, at.y, at.z);
   }

   public static boolean sectionShown(LevelRenderer level, BlockPos block) {
      return level.isSectionCompiledAndVisible(block);
   }

   public static int skyColor(Camera camera, float partialTick) {
      // 26.2 form: the sky colour attribute is a packed ARGB integer here,
      // not the vector the 26.3 attribute carries.
      return (Integer)camera.attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partialTick);
   }

   private static int channel(float value) {
      return Mth.clamp(Math.round(value * 255.0F), 0, 255);
   }

   public static boolean particlesApart() {
      return false;
   }

   public static boolean weatherApart() {
      return false;
   }
}
