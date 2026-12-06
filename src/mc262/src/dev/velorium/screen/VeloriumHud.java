package dev.velorium.screen;

import dev.velorium.render.PackChoice;
import dev.velorium.render.TerrainDraw;
import dev.velorium.settings.PackSession;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.network.chat.Component;

public final class VeloriumHud {
   private static boolean enabled = Boolean.getBoolean("velorium.hud");
   private static long lastFrameTime = System.currentTimeMillis();
   private static float smoothedFrametime = 16.6F;
   private static int frameCount = 0;
   private static int currentFps = 60;
   private static long lastFpsUpdate = System.currentTimeMillis();

   private VeloriumHud() {
   }

   public static boolean isEnabled() {
      return enabled;
   }

   public static void setEnabled(boolean value) {
      enabled = value;
   }

   public static void toggle() {
      enabled = !enabled;
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player != null) {
         minecraft.player.sendSystemMessage(Component.literal("§c[Velorium] §fPerformance HUD: " + (enabled ? "§aON" : "§cOFF")));
      }
   }

   public static void extract(GuiGraphicsExtractor graphics) {
      long now = System.currentTimeMillis();
      long delta = Math.max(1L, now - lastFrameTime);
      lastFrameTime = now;
      smoothedFrametime = smoothedFrametime * 0.9F + (float)delta * 0.1F;
      frameCount++;
      if (now - lastFpsUpdate >= 500L) {
         currentFps = (int)Math.round(frameCount * 1000.0 / (now - lastFpsUpdate));
         frameCount = 0;
         lastFpsUpdate = now;
      }

      if (enabled) {
         Minecraft minecraft = Minecraft.getInstance();
         if (!minecraft.gui.hud.isHidden() && !(minecraft.gui.screen() instanceof LevelLoadingScreen)) {
            if (!minecraft.gui.hud.getDebugOverlay().showDebugScreen()) {
               Font font = minecraft.font;
               int screenWidth = minecraft.getWindow().getGuiScaledWidth();
               int width = 172;
               int height = 54;
               int x = screenWidth - width - 6;
               int y = 6;
               ScreenDraw.panel(graphics, x, y, width, height);
               graphics.text(font, Component.literal("✦ VELORIUM VULKAN"), x + 6, y + 5, -52412);
               graphics.text(font, Component.literal(String.format("FPS: %d (%.1f ms)", currentFps, smoothedFrametime)), x + 6, y + 17, -1);
               Optional<PackSession> session = PackChoice.session();
               String packName = session.map(PackSession::packFileName).orElse("None");
               if (packName.length() > 22) {
                  packName = packName.substring(0, 19) + "...";
               }

               graphics.text(font, Component.literal("Pack: " + packName), x + 6, y + 29, -5592406);
               int dist = TerrainDraw.shadowDistanceChunks();
               graphics.text(font, Component.literal(String.format("Shadows: %dc | Vulkan 1.3", dist)), x + 6, y + 41, -26368);
            }
         }
      }
   }
}
