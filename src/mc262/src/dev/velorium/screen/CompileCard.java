package dev.velorium.screen;

import dev.velorium.Velorium;
import dev.velorium.render.PackChain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;

public final class CompileCard {
   private static final Identifier COMPILE_ICON = Identifier.fromNamespaceAndPath("velorium", "textures/gui/compiling.png");
   private static final long PULSE_MILLIS = 1000L;
   private static final int ICON_EDGE = 16;
   private static final int ICON_TEXTURE = 32;
   private static final int ICON_MARGIN = 3;
   private static final long DONE_MILLIS = 2500L;
   private static final long FADE_MILLIS = 800L;
   private static final long RAMP_MILLIS = 300L;
   private static final float FAINT = 0.05F;
   private static long shownAt;
   private static int shownFor;
   public static final boolean DEFAULT_WANTED = true;
   private static final String SETTING_FILE = "compile-card";
   private static Boolean wanted;

   private CompileCard() {
   }

   public static boolean wanted() {
      if (wanted == null) {
         wanted = read();
      }

      return wanted;
   }

   public static void setWanted(boolean asked) {
      wanted = asked;

      try {
         Path file = file();
         Files.createDirectories(file.getParent());
         Files.writeString(file, asked + "\n");
      } catch (RuntimeException | IOException var2) {
         Velorium.logger().warn("Could not store whether the compile corner shows, it holds for this session only", var2);
      }
   }

   private static boolean read() {
      try {
         Path file = file();
         return !Files.isRegularFile(file) ? true : !"false".equalsIgnoreCase(Files.readString(file).trim());
      } catch (RuntimeException | IOException var1) {
         return true;
      }
   }

   private static Path file() {
      return Velorium.platform().gameDirectory().resolve("velorium").resolve("compile-card");
   }

   public static void extract(GuiGraphicsExtractor graphics) {
      Minecraft minecraft = Minecraft.getInstance();
      if (wanted() && !minecraft.gui.hud.isHidden() && !(minecraft.gui.screen() instanceof LevelLoadingScreen)) {
         if (!minecraft.gui.hud.getDebugOverlay().showDebugScreen()) {
            Optional<Component> words = PackChain.compilingWords();
            long warmedFor = PackChain.warmedForMillis();
            if (!words.isEmpty() || warmedFor >= 0L) {
               long now = Util.getMillis();
               int load = PackChain.loadNumber();
               if (shownFor != load) {
                  shownFor = load;
                  shownAt = now;
               }

               float ease = ramp(now - shownAt);
               Font font = minecraft.font;
               int textX = 23;
               int textY = 3 + (16 - 9) / 2 + 1;
               if (words.isPresent()) {
                  float phase = (float)(now % 1000L) / 1000.0F;
                  float pulse = 0.75F + 0.25F * (float)Math.cos((Math.PI * 2) * phase);
                  icon(graphics, ease * pulse);
                  word(graphics, font, words.get(), textX, textY, ease, 1.0F, 0.4F, 0.3F);
               } else if (warmedFor < 3300L) {
                  float out = warmedFor <= 2500L ? 1.0F : 1.0F - (float)(warmedFor - 2500L) / 800.0F;
                  icon(graphics, ease * out);
                  word(graphics, font, Component.translatable("overlay.velorium.compiled"), textX, textY, out, 1.0F, 0.72F, 0.45F);
               }
            }
         }
      }
   }

   private static float ramp(long sinceMillis) {
      return Math.min(1.0F, (float)sinceMillis / 300.0F);
   }

   private static void icon(GuiGraphicsExtractor graphics, float alpha) {
      if (!(alpha < 0.05F)) {
         graphics.blit(RenderPipelines.GUI_TEXTURED, COMPILE_ICON, 3, 3, 0.0F, 0.0F, 16, 16, 32, 32, 32, 32, ARGB.colorFromFloat(alpha, 1.0F, 1.0F, 1.0F));
      }
   }

   private static void word(GuiGraphicsExtractor graphics, Font font, Component words, int x, int y, float alpha, float red, float green, float blue) {
      if (!(alpha < 0.05F)) {
         graphics.text(font, words, x, y, ARGB.colorFromFloat(alpha, red, green, blue), true);
      }
   }
}
