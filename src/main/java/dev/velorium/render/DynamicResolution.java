package dev.velorium.render;

import dev.velorium.Velorium;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/**
 * Dynamic resolution scaling: a feedback loop over the static render scale.
 * While it is on, the scale the world renders at is nudged in 5% steps
 * towards whatever holds the player's target frame rate — down when frames
 * run long, back up when there is headroom — and never above the scale the
 * player (or the pack, or an upscaling preset) chose, nor below half the
 * window. It owns no rendering itself; {@code RenderScale} asks it once per
 * world frame what percent to use.
 *
 * The loop is deliberately slow to change its mind. Frame time is an
 * exponential average with each sample clamped to 100 ms, so one hitch
 * (a chunk load, a shader compile) cannot tank the scale; a change needs
 * the average to sit outside the deadband around the target (10% over,
 * 15% under); a step down then buys a 30-frame cooldown, and a step up
 * additionally needs three consecutive headroom readings, so the scale
 * settles instead of hunting and the picture does not pulse. Off — the
 * default — the static scale rules exactly as it always did.
 *
 * The choice lives in velorium/dynamic-resolution.txt. The options slider
 * offers targets of 30–120 fps; the file accepts 5–240 so a test rig can
 * ask for frame times a software rasteriser can actually beat.
 */
public final class DynamicResolution {
   private static final String FILE = "dynamic-resolution.txt";
   public static final int TARGET_DEFAULT = 60;
   private static final int TARGET_SMALLEST = 5;
   private static final int TARGET_LARGEST = 240;
   private static final int STEP = 5;
   private static final int FLOOR = 50;
   private static final int COOLDOWN_FRAMES = 30;
   private static final int WARMUP_FRAMES = 60;
   private static final int HEADROOM_EVALUATIONS = 3;
   private static final double EMA_ALPHA = 0.05;
   private static final double SAMPLE_CLAMP_MILLIS = 100.0;
   /** The deadband around the target: above target × OVER the scale steps
    *  down, below target × UNDER it may step back up. */
   private static final double OVER = 1.10;
   private static final double UNDER = 0.85;

   private static Boolean enabled;
   private static int targetFps = TARGET_DEFAULT;

   private static int dynamic = -1;
   private static double emaMillis;
   private static long lastNanos;
   private static int measured;
   private static int sinceChange;
   private static int headroomStreak;

   private DynamicResolution() {
   }

   public static boolean enabled() {
      read();
      return enabled;
   }

   public static int targetFps() {
      read();
      return targetFps;
   }

   public static void setEnabled(boolean asked) {
      read();
      enabled = asked;
      write();
      forget();
      Velorium.logger().info("Dynamic resolution {}, target {} fps", asked ? "on" : "off", targetFps);
   }

   public static void setTargetFps(int asked) {
      read();
      targetFps = Math.max(TARGET_SMALLEST, Math.min(TARGET_LARGEST, asked));
      write();
   }

   /** Drops the loop's state; the next frame reseeds it at the base scale. */
   public static void forget() {
      dynamic = -1;
      emaMillis = 0.0;
      lastNanos = 0L;
      measured = 0;
      sinceChange = 0;
      headroomStreak = 0;
   }

   /**
    * The percent to render at this frame, given the statically chosen base.
    * Called once per world frame by the render scale; {@code nowNanos} is
    * the caller's clock so the loop can be driven synthetically in tests.
    */
   public static int adjust(int basePercent, long nowNanos) {
      if (!enabled()) {
         return basePercent;
      } else {
         int floor = Math.min(FLOOR, basePercent);
         if (dynamic < 0) {
            dynamic = basePercent;
            lastNanos = nowNanos;
            return dynamic;
         } else {
            long elapsed = nowNanos - lastNanos;
            lastNanos = nowNanos;
            if (elapsed > 0L) {
               double sample = Math.min(elapsed / 1000000.0, SAMPLE_CLAMP_MILLIS);
               emaMillis = emaMillis == 0.0 ? sample : emaMillis + (sample - emaMillis) * EMA_ALPHA;
               measured++;
               sinceChange++;
            }

            dynamic = Math.max(floor, Math.min(basePercent, dynamic));
            if (measured >= WARMUP_FRAMES && sinceChange >= COOLDOWN_FRAMES) {
               double targetMillis = 1000.0 / targetFps();
               if (emaMillis > targetMillis * OVER) {
                  headroomStreak = 0;
                  if (dynamic > floor) {
                     dynamic = Math.max(floor, dynamic - STEP);
                     sinceChange = 0;
                     Velorium.logger()
                        .info(
                           "Dynamic resolution: frames averaging {} ms against a {} ms target, render scale down to {}%",
                           new Object[]{Math.round(emaMillis), Math.round(targetMillis), dynamic}
                        );
                  }
               } else if (emaMillis < targetMillis * UNDER) {
                  if (++headroomStreak >= HEADROOM_EVALUATIONS) {
                     headroomStreak = 0;
                     sinceChange = 0;
                     if (dynamic < basePercent) {
                        dynamic = Math.min(basePercent, dynamic + STEP);
                        Velorium.logger()
                           .info(
                              "Dynamic resolution: frames averaging {} ms against a {} ms target, render scale up to {}%",
                              new Object[]{Math.round(emaMillis), Math.round(targetMillis), dynamic}
                           );
                     }
                  }
               } else {
                  headroomStreak = 0;
               }
            }

            return dynamic;
         }
      }
   }

   private static void read() {
      if (enabled == null) {
         enabled = false;
         Path file = file();
         if (file != null && Files.isRegularFile(file)) {
            try {
               for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                  int split = line.indexOf(61);
                  if (split > 0) {
                     String key = line.substring(0, split).trim().toLowerCase(Locale.ROOT);
                     String value = line.substring(split + 1).trim().toLowerCase(Locale.ROOT);
                     if (key.equals("enabled")) {
                        enabled = Boolean.parseBoolean(value);
                     } else if (key.equals("target")) {
                        try {
                           targetFps = Math.max(TARGET_SMALLEST, Math.min(TARGET_LARGEST, Integer.parseInt(value)));
                        } catch (NumberFormatException ignored) {
                        }
                     }
                  }
               }
            } catch (RuntimeException | IOException var6) {
               Velorium.logger().warn("Velorium could not read {}, so dynamic resolution stays off", file, var6);
               enabled = false;
               targetFps = TARGET_DEFAULT;
            }
         }
      }
   }

   private static void write() {
      Path file = file();
      if (file != null) {
         try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "enabled=" + enabled + "\ntarget=" + targetFps + "\n", StandardCharsets.UTF_8);
         } catch (RuntimeException | IOException var2) {
            Velorium.logger().error("Velorium could not write the dynamic resolution choice to {}", file, var2);
         }
      }
   }

   private static Path file() {
      Minecraft minecraft = Minecraft.getInstance();
      Path directory = minecraft == null ? null : minecraft.gameDirectory.toPath();
      return directory == null ? Path.of("velorium", FILE) : directory.resolve("velorium").resolve(FILE);
   }
}
