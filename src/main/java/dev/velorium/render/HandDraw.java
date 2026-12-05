package dev.velorium.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import dev.velorium.Velorium;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;

public final class HandDraw {
   private static final float DEPTH = 0.125F;
   private static final float NEAR = 0.05F;
   private static volatile boolean wanted;
   private static HandDraw.Half half;
   private static HandDraw instance;
   private static boolean failed;
   private final RenderBuffers buffers;
   private final SubmitNodeStorage submits;
   private final FeatureRenderDispatcher dispatcher;
   private final ProjectionMatrixBuffer bound;
   private final Projection perspective = new Projection();
   private final Matrix4f volume = new Matrix4f();
   private final Matrix4f drawn = new Matrix4f();
   private final Matrix4f head = new Matrix4f();

   private HandDraw(Minecraft minecraft) {
      this.buffers = new RenderBuffers(0);
      this.submits = new SubmitNodeStorage();
      this.dispatcher = new FeatureRenderDispatcher(
         this.buffers, minecraft.getModelManager(), minecraft.getAtlasManager(), minecraft.font, minecraft.gameRenderer.gameRenderState()
      );
      this.bound = new ProjectionMatrixBuffer("Velorium hand");
   }

   static void wanted(boolean asked) {
      wanted = asked;
      EntityMesh.ask();
   }

   static void stopped() {
      wanted = false;
   }

   static boolean wanted() {
      return wanted;
   }

   public static boolean diverted() {
      return wanted && !failed && PackChain.entities() != null;
   }

   public static boolean draws() {
      Minecraft minecraft = Minecraft.getInstance();
      GameRenderState state = minecraft.gameRenderer.gameRenderState();
      return diverted() && minecraft.player != null && shows(minecraft, state, state.levelRenderState.cameraRenderState);
   }

   static boolean drawing() {
      return half != null;
   }

   static boolean drawingSolid() {
      return half == HandDraw.Half.SOLID;
   }

   static Matrix4fc volume() {
      return half != null && instance != null ? instance.volume : null;
   }

   static Matrix4fc bob() {
      return half != null && instance != null ? CameraBob.pose() : null;
   }

   public static boolean skip(ItemStack held) {
      HandDraw.Half which = half;
      return which != null && translucent(held) != (which == HandDraw.Half.TRANSLUCENT);
   }

   public static void drawSolid() {
      draw(HandDraw.Half.SOLID);
   }

   public static void drawTranslucent() {
      draw(HandDraw.Half.TRANSLUCENT);
      if (instance != null) {
         instance.buffers.endFrame();
      }
   }

   public static void close() {
      HandDraw hand = instance;
      instance = null;
      if (hand != null) {
         hand.dispatcher.close();
         hand.bound.close();
         hand.buffers.close();
      }
   }

   private static void draw(HandDraw.Half which) {
      if (draws()) {
         HandDraw hand = instance();
         if (hand != null) {
            hand.submit(which);
         }
      }
   }

   private static HandDraw instance() {
      if (instance == null && !failed) {
         try {
            instance = new HandDraw(Minecraft.getInstance());
         } catch (GpuDeviceLossException var1) {
            throw var1;
         } catch (RuntimeException var2) {
            failed = true;
            Velorium.logger()
               .error(
                  "Velorium could not build the renderer it draws the hand with, so the game keeps its own hand, drawn after the pack's image rather than into it",
                  var2
               );
         }
      }

      return instance;
   }

   private static boolean shows(Minecraft minecraft, GameRenderState state, CameraRenderState camera) {
      return minecraft.gameMode != null
         && !camera.isPanoramicMode
         && state.optionsRenderState.cameraType.isFirstPerson()
         && !camera.entityRenderState.isSleeping
         && !state.guiRenderState.isHudHidden
         && minecraft.gameMode.getPlayerMode() != GameType.SPECTATOR;
   }

   private static boolean translucent(ItemStack held) {
      return held.getItem() instanceof BlockItem block
         ? Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(block.getBlock().defaultBlockState()).hasMaterialFlag(1)
         : false;
   }

   private void submit(HandDraw.Half which) {
      Minecraft minecraft = Minecraft.getInstance();
      LocalPlayer player = minecraft.player;
      GameRenderer gameRenderer = minecraft.gameRenderer;
      GameRenderState state = gameRenderer.gameRenderState();
      CameraRenderState camera = state.levelRenderState.cameraRenderState;
      if (player != null) {
         float partial = gameRenderer.mainCamera().getCameraEntityPartialTicks(minecraft.getDeltaTracker());
         int light = minecraft.getEntityRenderDispatcher().getPackedLightCoords(player, partial);
         this.perspective.setupPerspective(0.05F, camera.depthFar, camera.hudFov, state.windowRenderState.width, state.windowRenderState.height);
         this.volume.translation(0.0F, 0.0F, 0.4375F).scale(1.0F, 1.0F, 0.125F).mul(this.perspective.getMatrix(this.head));
         this.drawn.set(this.volume).mul(CameraBob.pose());
         RenderSystem.backupProjectionMatrix();
         Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();
         modelViewStack.pushMatrix();
         half = which;

         try {
            RenderSystem.setProjectionMatrix(this.bound.getBuffer(this.drawn), ProjectionType.PERSPECTIVE);
            modelViewStack.identity();
            GameRender.submitHands(gameRenderer, partial, new PoseStack(), this.submits, player, light);
            GameRender.renderAllFeatures(this.dispatcher, this.submits, () -> "Velorium hand");
         } finally {
            half = null;
            modelViewStack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
         }
      }
   }

   private static enum Half {
      SOLID,
      TRANSLUCENT;
   }
}
