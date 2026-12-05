package dev.velorium.render.timing;

import dev.velorium.Velorium;
import java.nio.file.Files;
import java.util.Locale;
import net.caffeinemc.mods.sodium.client.gpu.device.backend.DrawBackend;
import net.minecraft.client.Minecraft;

public final class RingTimings {
   private static final int REPORT_SECONDS = Integer.getInteger("velorium.ringTimings", 0);
   private static final boolean ENABLED = REPORT_SECONDS > 0;
   private static final boolean KEEP = Boolean.getBoolean("velorium.keepShadowRotate");
   private static final long NANOS_PER_SECOND = 1000000000L;
   private static int rotatesThisFrame;
   private static long begin;
   private static long frames;
   private static long firstNanos;
   private static long firstCount;
   private static long firstMax;
   private static long secondNanos;
   private static long secondCount;
   private static long secondMax;
   private static long lastReport;
   private static boolean loggedBackend;
   private static Boolean keepFromFile;

   private RingTimings() {
   }

   public static boolean keepSecondRotate() {
      if (KEEP) {
         return true;
      } else {
         if (keepFromFile == null) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.gameDirectory == null) {
               return false;
            }

            keepFromFile = Files.isRegularFile(minecraft.gameDirectory.toPath().resolve("velorium").resolve("keep-shadow-rotate"));
         }

         return keepFromFile;
      }
   }

   public static void beginRotate() {
      if (ENABLED) {
         begin = System.nanoTime();
      }
   }

   public static void endRotate() {
      if (ENABLED) {
         long dt = System.nanoTime() - begin;
         rotatesThisFrame++;
         if (rotatesThisFrame == 1) {
            firstNanos += dt;
            firstCount++;
            if (dt > firstMax) {
               firstMax = dt;
            }
         } else if (rotatesThisFrame == 2) {
            secondNanos += dt;
            secondCount++;
            if (dt > secondMax) {
               secondMax = dt;
            }
         }

         if (!loggedBackend) {
            loggedBackend = true;
            Velorium.logger().info("Ring timings: backend {}, keepShadowRotate {}", DrawBackend.BACKEND, keepSecondRotate());
         }
      }
   }

   public static void endFrame() {
      if (ENABLED) {
         long now = System.nanoTime();
         if (lastReport == 0L) {
            lastReport = now;
         }

         frames++;
         rotatesThisFrame = 0;
         if (now - lastReport >= REPORT_SECONDS * 1000000000L) {
            report(now);
         }
      }
   }

   private static void report(long now) {
      double seconds = (now - lastReport) / 1.0E9;
      Velorium.logger()
         .info(
            "Ring timings over {} s, {} frames, backend {}, keepShadowRotate {}",
            new Object[]{String.format(Locale.ROOT, "%.1f", seconds), frames, DrawBackend.BACKEND, keepSecondRotate()}
         );
      Velorium.logger().info("  first rotate:  {} ms avg, {} ms max, {} times", new Object[]{millis(firstNanos, firstCount), millis(firstMax, 1L), firstCount});
      Velorium.logger()
         .info("  second rotate: {} ms avg, {} ms max, {} times", new Object[]{millis(secondNanos, secondCount), millis(secondMax, 1L), secondCount});
      frames = 0L;
      firstNanos = 0L;
      firstCount = 0L;
      firstMax = 0L;
      secondNanos = 0L;
      secondCount = 0L;
      secondMax = 0L;
      lastReport = now;
   }

   private static String millis(long nanos, long count) {
      return count == 0L ? "  0.000" : String.format(Locale.ROOT, "%7.3f", nanos / 1000000.0 / count);
   }
}
