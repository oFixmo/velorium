package dev.velorium.render;

import dev.velorium.Velorium;
import dev.velorium.settings.QualityPreset;
import dev.velorium.settings.UpscaleMode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/**
 * Owns the player's upscaling choice — the mode and the custom percentage behind it —
 * kept in velorium/upscaling.txt so it survives restarts and applies to every pack.
 *
 * A preset mode wins over the per-pack render scale stored in velorium/pack.txt; with
 * the mode OFF the per-pack scale rules exactly as it always did, and the temporal fold
 * keeps its own stored answer. Any mode other than OFF also switches the temporal fold
 * on: a preset without accumulation is just the spatial FSR 1.0 path, which crawls in
 * motion, and the whole point of the presets is that they do not.
 *
 * Whether the reduced-size world is finished with FSR 1 at all is its own switch
 * (the fsr key, off unless the player turns it on): with it off, the render scale
 * still draws the world smaller, but the picture is scaled up plainly and neither
 * EASU nor RCAS runs, so the sharpening below has nothing to sharpen.
 */
public final class UpscaleSettings {
   private static final String FILE = "upscaling.txt";
   private static final int CUSTOM_SMALLEST = 25;
   private static final int CUSTOM_LARGEST = 100;
   private static final int CUSTOM_DEFAULT = 67;
   /** The RCAS sharpening the FSR 1 path shipped with before it had a slider:
    *  exponent 0.2 in AMD's terms, which the slider scale below maps to 90. */
   public static final int SHARPNESS_DEFAULT = 90;
   private static final int SHARPNESS_SMALLEST = 0;
   private static final int SHARPNESS_LARGEST = 100;
   private static UpscaleMode mode;
   private static int customPercent = CUSTOM_DEFAULT;
   private static int sharpness = SHARPNESS_DEFAULT;
   /** FSR 1 finishes a reduced-size world only when the player turns it on. */
   private static boolean fsrEnabled;

   private UpscaleSettings() {
   }

   public static UpscaleMode mode() {
      read();
      return mode;
   }

   public static int customPercent() {
      read();
      return customPercent;
   }

   public static void setMode(UpscaleMode asked) {
      read();
      mode = asked == null ? UpscaleMode.DEFAULT : asked;
      write();
      applyForPack(PackChoice.renderScale());
   }

   public static void setCustomPercent(int asked) {
      read();
      customPercent = Math.max(CUSTOM_SMALLEST, Math.min(CUSTOM_LARGEST, asked));
      write();
      applyForPack(PackChoice.renderScale());
   }

   /** The player's RCAS sharpening, 0–100. Read by the render scale every frame. */
   public static int sharpness() {
      read();
      return sharpness;
   }

   public static void setSharpness(int asked) {
      read();
      sharpness = Math.max(SHARPNESS_SMALLEST, Math.min(SHARPNESS_LARGEST, asked));
      write();
   }

   /** Whether FSR 1 (EASU + RCAS) finishes a reduced-size world. Off by default;
    *  read by the render scale every frame, so flipping it applies at once. */
   public static boolean fsrEnabled() {
      read();
      return fsrEnabled;
   }

   public static void setFsrEnabled(boolean asked) {
      read();
      fsrEnabled = asked;
      write();
      Velorium.logger().info("FSR 1 upscaling is now {}", asked ? "on" : "off");
   }

   /** The render scale that actually rules: the mode's, unless the mode is OFF. */
   public static int effectivePercent(int packPercent) {
      read();
      return mode == UpscaleMode.OFF ? packPercent : mode.percent(customPercent);
   }

   /**
    * Points the render scale and the temporal fold at the choice, given the per-pack
    * percentage the pack file asked for. Called wherever the pack's own scale used to
    * be applied directly, and whenever the choice itself changes.
    */
   public static void applyForPack(int packPercent) {
      read();
      int effective = effectivePercent(packPercent);
      RenderScale.wanted(effective);
      // The Potato preset drops the fold whatever the mode says: its two
      // display-resolution history surfaces are the memory the tier exists to save.
      boolean fold = effective < 100
         && (mode != UpscaleMode.OFF || TemporalAccumulation.wanted())
         && QualityPresets.current() != QualityPreset.POTATO;
      TemporalAccumulation.setWanted(fold);
      Velorium.logger()
         .info(
            "Upscaling {}: the world renders at {}%{} and temporal accumulation is {}",
            mode.word(),
            effective,
            mode == UpscaleMode.OFF ? " (the pack's own render scale)" : "",
            fold ? "on" : "off"
         );
   }

   private static void read() {
      if (mode == null) {
         mode = UpscaleMode.DEFAULT;
         Path file = file();
         if (file == null || !Files.isRegularFile(file)) {
            return;
         }

         try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
               int split = line.indexOf(61);
               if (split > 0) {
                  String key = line.substring(0, split).trim().toLowerCase(Locale.ROOT);
                  String value = line.substring(split + 1).trim().toLowerCase(Locale.ROOT);
                  if (key.equals("mode")) {
                     UpscaleMode parsed = UpscaleMode.named(value);
                     if (parsed != null) {
                        mode = parsed;
                     }
                  } else if (key.equals("custom")) {
                     try {
                        customPercent = Math.max(CUSTOM_SMALLEST, Math.min(CUSTOM_LARGEST, Integer.parseInt(value)));
                     } catch (NumberFormatException ignored) {
                     }
                  } else if (key.equals("sharpness")) {
                     try {
                        sharpness = Math.max(SHARPNESS_SMALLEST, Math.min(SHARPNESS_LARGEST, Integer.parseInt(value)));
                     } catch (NumberFormatException ignored) {
                     }
                  } else if (key.equals("fsr")) {
                     fsrEnabled = value.equals("on") || value.equals("true");
                  }
               }
            }
         } catch (RuntimeException | IOException var8) {
            Velorium.logger().warn("Velorium could not read {}, so upscaling stays off", file, var8);
            mode = UpscaleMode.DEFAULT;
            customPercent = CUSTOM_DEFAULT;
            sharpness = SHARPNESS_DEFAULT;
            fsrEnabled = false;
         }
      }
   }

   private static void write() {
      Path file = file();
      if (file != null) {
         try {
            Files.createDirectories(file.getParent());
            Files.writeString(
               file, "mode=" + mode.word() + "\ncustom=" + customPercent + "\nsharpness=" + sharpness + "\nfsr=" + (fsrEnabled ? "on" : "off") + "\n", StandardCharsets.UTF_8
            );
         } catch (RuntimeException | IOException var2) {
            Velorium.logger().error("Velorium could not write the upscaling choice to {}", file, var2);
         }
      }
   }

   private static Path file() {
      Minecraft minecraft = Minecraft.getInstance();
      Path directory = minecraft == null ? null : minecraft.gameDirectory.toPath();
      return directory == null ? Path.of("velorium", FILE) : directory.resolve("velorium").resolve(FILE);
   }
}
