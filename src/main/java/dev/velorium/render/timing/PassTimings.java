package dev.velorium.render.timing;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.device.GpuDevice;
import dev.velorium.Velorium;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Map.Entry;
import java.util.function.Supplier;

public final class PassTimings {
   private static final int REPORT_SECONDS = Integer.getInteger("velorium.passTimings", 0);
   private static final boolean ENABLED = REPORT_SECONDS > 0;
   private static final int PASSES_PER_FRAME = 256;
   private static final int QUERIES_PER_FRAME = 512;
   private static final int SLOTS = 8;
   private static final int ROWS = 24;
   private static final long NANOS_PER_SECOND = 1000000000L;
   private static GpuQueryPool pool;
   private static float nanosPerTick;
   private static long frameNumber;
   private static PassTimings.Frame current;
   private static final ArrayDeque<PassTimings.Frame> pending = new ArrayDeque<>();
   private static final Map<String, PassTimings.Row> rows = new HashMap<>();
   private static long framesSummed;
   private static long framesDropped;
   private static long framesOverflowed;
   private static long passTicks;
   private static long spanTicks;
   private static long frameEnds;
   private static long lastReport;
   private static final int CENSUS_PROPERTY = Integer.getInteger("velorium.passCensus", 0);
   private static final boolean KEEP_PROPERTY = Boolean.getBoolean("velorium.keepRedoneWork");
   private static final String KEEP_ARM_FILE = "keep-redone-work";
   private static int keepRedone = -1;
   private static final boolean FIRST_DRAW_PROPERTY = Boolean.getBoolean("velorium.keepFirstDrawCompiles");
   private static final String FIRST_DRAW_ARM_FILE = "keep-first-draw-compiles";
   private static int keepFirstDraw = -1;
   private static final int ARMED_BY_FILE_SECONDS = 5;
   private static final String CENSUS_ARM_FILE = "pass-census";
   private static int censusSeconds = -1;
   private static long lastCensus;
   private static boolean censusPrinted;
   private static boolean censusArmed;
   private static boolean censusComplete;
   private static int censusPasses;
   private static int censusClears;
   private static int censusCopies;
   private static int censusSubmits;
   private static Supplier<String> censusOpenLabel;
   private static final Map<String, Integer> censusLabels = new HashMap<>();
   private static final Map<String, Map<String, Integer>> censusReopens = new HashMap<>();
   private static int censusSlices;
   private static int censusProgramWalks;
   private static int censusFarSections;
   private static long censusFrames;
   private static long censusFramesAt;
   private static final long[] censusIntervals = new long[4096];
   private static int censusIntervalsAt;
   private static int censusIntervalsHeld;
   private static long lastFrameAt;
   private static long censusFramesMissingMap;
   private static long censusFramesDecidingMap;

   private PassTimings() {
   }

   public static void shadowMap(boolean missed) {
      censusFramesDecidingMap++;
      if (missed) {
         censusFramesMissingMap++;
      }
   }

   public static void armCensus() {
      if (!censusPrinted && !censusArmed) {
         if (lastCensus == 0L || System.nanoTime() - lastCensus >= censusSeconds() * 1000000000L) {
            censusArmed = true;
            censusComplete = false;
            censusPasses = 0;
            censusClears = 0;
            censusCopies = 0;
            censusSlices = 0;
            censusProgramWalks = 0;
            censusFarSections = 0;
            censusSubmits = 0;
            censusOpenLabel = null;
            censusLabels.clear();
            censusReopens.clear();
         }
      }
   }

   public static boolean censusArmed() {
      return censusArmed;
   }

   public static void censusReopen(Supplier<String> label, String cause) {
      if (censusArmed) {
         String name = label == null ? "an unnamed pass" : label.get();
         censusReopens.computeIfAbsent(name, key -> new HashMap<>()).merge(cause, 1, Integer::sum);
      }
   }

   public static void finishCensus() {
      if (!censusPrinted && censusArmed) {
         censusComplete = true;
      }
   }

   public static void resetCensus() {
      censusPrinted = false;
      censusArmed = false;
      censusComplete = false;
      censusPasses = 0;
      censusClears = 0;
      censusCopies = 0;
      censusSlices = 0;
      censusProgramWalks = 0;
      censusFarSections = 0;
      censusSubmits = 0;
      lastCensus = 0L;
      lastFrameAt = 0L;
      censusIntervalsAt = 0;
      censusIntervalsHeld = 0;
      censusFramesMissingMap = 0L;
      censusFramesDecidingMap = 0L;
      censusSeconds = -1;
      keepRedone = -1;
      keepFirstDraw = -1;
      censusOpenLabel = null;
      censusLabels.clear();
      censusReopens.clear();
   }

   private static int censusSeconds() {
      if (censusSeconds >= 0) {
         return censusSeconds;
      } else {
         censusSeconds = CENSUS_PROPERTY > 0 ? CENSUS_PROPERTY : armedByFile();
         return censusSeconds;
      }
   }

   public static boolean keepRedoneWork() {
      if (keepRedone < 0) {
         keepRedone = !KEEP_PROPERTY && armFile("keep-redone-work") == null ? 0 : 1;
      }

      return keepRedone == 1;
   }

   public static boolean keepFirstDrawCompiles() {
      if (keepFirstDraw < 0) {
         keepFirstDraw = !FIRST_DRAW_PROPERTY && armFile("keep-first-draw-compiles") == null ? 0 : 1;
      }

      return keepFirstDraw == 1;
   }

   private static Path armFile(String name) {
      try {
         Path file = Velorium.platform().gameDirectory().resolve("velorium").resolve(name);
         return Files.isRegularFile(file) ? file : null;
      } catch (RuntimeException var2) {
         return null;
      }
   }

   private static int armedByFile() {
      Path file = armFile("pass-census");
      if (file == null) {
         return 0;
      } else {
         try {
            String asked = Files.readString(file).trim();
            if (asked.isEmpty()) {
               return 5;
            } else {
               int seconds = Integer.parseInt(asked);
               return seconds > 0 ? seconds : 5;
            }
         } catch (RuntimeException | IOException var3) {
            return 5;
         }
      }
   }

   public static void censusSubmit() {
      if (censusArmed) {
         censusSubmits++;
      }
   }

   public static void censusClear() {
      if (censusArmed) {
         censusClears++;
      }
   }

   public static void censusCopy() {
      if (censusArmed) {
         censusCopies++;
      }
   }

   public static void censusSlice() {
      if (censusArmed) {
         censusSlices++;
      }
   }

   public static void censusProgramWalk() {
      if (censusArmed) {
         censusProgramWalks++;
      }
   }

   public static void censusFarSections(int built) {
      if (censusArmed) {
         censusFarSections += built;
      }
   }

   public static void open(CommandEncoder encoder, Supplier<String> label) {
      if (censusArmed) {
         censusOpenLabel = label;
      }

      if (ENABLED) {
         PassTimings.Frame frame = current;
         if (frame == null) {
            frame = start();
         }

         if (!frame.open) {
            if (frame.count == 256) {
               frame.overflow = true;
            } else {
               encoder.writeTimestamp(pool, frame.slot * 512 + frame.count * 2);
               frame.openLabel = label;
               frame.open = true;
            }
         }
      }
   }

   public static void close(CommandEncoder encoder) {
      if (censusArmed && censusOpenLabel != null) {
         String name = censusOpenLabel.get();
         censusLabels.merge(name, 1, Integer::sum);
         censusPasses++;
         censusOpenLabel = null;
      }

      if (ENABLED) {
         PassTimings.Frame frame = current;
         if (frame != null && frame.open) {
            encoder.writeTimestamp(pool, frame.slot * 512 + frame.count * 2 + 1);
            frame.labels[frame.count] = frame.openLabel.get();
            frame.count++;
            frame.open = false;
            frame.openLabel = null;
         }
      }
   }

   public static void endFrame() {
      censusFrames++;
      long frameAt = System.nanoTime();
      if (censusFramesAt == 0L) {
         censusFramesAt = frameAt;
      }

      if (lastFrameAt != 0L) {
         censusIntervals[censusIntervalsAt] = frameAt - lastFrameAt;
         censusIntervalsAt = (censusIntervalsAt + 1) % censusIntervals.length;
         if (censusIntervalsHeld < censusIntervals.length) {
            censusIntervalsHeld++;
         }
      }

      lastFrameAt = frameAt;
      if (censusComplete && !censusPrinted) {
         printCensus();
         lastCensus = System.nanoTime();
         censusPrinted = censusSeconds() <= 0;
      }

      censusArmed = false;
      censusComplete = false;
      if (ENABLED) {
         long now = System.nanoTime();
         if (lastReport == 0L) {
            lastReport = now;
         }

         frameEnds++;
         PassTimings.Frame frame = current;
         if (frame != null) {
            current = null;
            pending.addLast(frame);
         }

         resolve();
         if (now - lastReport >= REPORT_SECONDS * 1000000000L) {
            report(now);
         }
      }
   }

   private static void printCensus() {
      Velorium.logger()
         .info(
            "{} opened {} render passes, cleared {} textures and copied {}, for {} queue submits",
            new Object[]{
               censusSeconds() > 0 ? "A frame of this pack" : "This pack's first full frame", censusPasses, censusClears, censusCopies, censusSubmits
            }
         );
      Velorium.logger()
         .info(
            "  and redid {} uniform slices, {} terrain program walks and {} far terrain sections",
            new Object[]{censusSlices, censusProgramWalks, censusFarSections}
         );
      printRate();
      List<Entry<String, Integer>> sorted = new ArrayList<>(censusLabels.entrySet());
      sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
      int shown = 0;
      int restPasses = 0;
      int restLabels = 0;

      for (Entry<String, Integer> entry : sorted) {
         if (shown < 24) {
            Velorium.logger().info("  x{}  {}", entry.getValue(), entry.getKey());
            printReopens(entry.getKey());
            shown++;
         } else {
            restPasses += entry.getValue();
            restLabels++;
         }
      }

      if (restLabels > 0) {
         Velorium.logger().info("  x{}  {} other labels", restPasses, restLabels);
      }
   }

   private static void printRate() {
      long now = System.nanoTime();
      double seconds = (now - censusFramesAt) / 1.0E9;
      if (censusFrames > 0L && seconds > 0.0) {
         Velorium.logger()
            .info(
               "  {} frames a second over the last {} s, {} ms a frame",
               new Object[]{
                  String.format(Locale.ROOT, "%.1f", censusFrames / seconds),
                  String.format(Locale.ROOT, "%.1f", seconds),
                  String.format(Locale.ROOT, "%.2f", seconds * 1000.0 / censusFrames)
               }
            );
         if (!ENABLED) {
            printSpread();
            printMissedMaps();
         }
      }

      censusFrames = 0L;
      censusFramesAt = now;
   }

   private static void printSpread() {
      int held = censusIntervalsHeld;
      if (held >= 200) {
         long[] sorted = new long[held];
         System.arraycopy(censusIntervals, 0, sorted, 0, held);
         Arrays.sort(sorted);
         long median = sorted[held / 2];
         long late = median * 2L;
         int lateFrames = 0;

         for (long interval : sorted) {
            if (interval > late) {
               lateFrames++;
            }
         }

         Velorium.logger()
            .info(
               "  middle frame {} ms, one in a hundred over {} ms, worst {} ms, {} of the last {} frames late",
               new Object[]{wallMillis(median), wallMillis(sorted[(int)(held * 0.99)]), wallMillis(sorted[held - 1]), lateFrames, held}
            );
      }
   }

   private static void printMissedMaps() {
      if (censusFramesMissingMap != 0L) {
         Velorium.logger()
            .info("  {} of {} frames this pack drew read a shadow map the frame that planned it never drew", censusFramesMissingMap, censusFramesDecidingMap);
      }
   }

   private static String wallMillis(long nanos) {
      return String.format(Locale.ROOT, "%.2f", nanos / 1000000.0);
   }

   private static void printReopens(String label) {
      Map<String, Integer> causes = censusReopens.get(label);
      if (causes != null) {
         List<Entry<String, Integer>> sorted = new ArrayList<>(causes.entrySet());
         sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

         for (Entry<String, Integer> cause : sorted) {
            Velorium.logger().info("        x{}  because {}", cause.getValue(), cause.getKey());
         }
      }
   }

   private static PassTimings.Frame start() {
      if (pool == null) {
         GpuDevice device = RenderSystem.getDevice();
         pool = device.createTimestampQueryPool(4096);
         nanosPerTick = device.getDeviceInfo().timestampPeriod();
      }

      int slot = (int)(frameNumber % 8L);
      frameNumber++;
      PassTimings.Frame oldest = pending.peekFirst();
      if (oldest != null && oldest.slot == slot) {
         pending.pollFirst();
         framesDropped++;
      }

      PassTimings.Frame frame = new PassTimings.Frame(slot);
      current = frame;
      return frame;
   }

   private static void resolve() {
      while (!pending.isEmpty()) {
         PassTimings.Frame frame = pending.peekFirst();
         if (frame.count > 0) {
            OptionalLong[] values = pool.getValues(frame.slot * 512, frame.count * 2);

            for (OptionalLong value : values) {
               if (value.isEmpty()) {
                  return;
               }
            }

            long first = Long.MAX_VALUE;
            long last = Long.MIN_VALUE;

            for (int i = 0; i < frame.count; i++) {
               long begin = values[i * 2].getAsLong();
               long end = values[i * 2 + 1].getAsLong();
               long ticks = end - begin;
               PassTimings.Row row = rows.computeIfAbsent(frame.labels[i], label -> new PassTimings.Row());
               row.ticks += ticks;
               row.count++;
               passTicks += ticks;
               first = Math.min(first, begin);
               last = Math.max(last, end);
            }

            spanTicks += last - first;
         }

         if (frame.overflow) {
            framesOverflowed++;
         }

         framesSummed++;
         pending.pollFirst();
      }
   }

   private static void report(long now) {
      double seconds = (now - lastReport) / 1.0E9;
      if (framesSummed == 0L) {
         Velorium.logger().info("Pass timings over {} s: no frame answered yet", String.format(Locale.ROOT, "%.1f", seconds));
      } else {
         double frames = framesSummed;
         double betweenFrames = frameEnds == 0L ? 0.0 : seconds * 1000.0 / frameEnds;
         Velorium.logger()
            .info(
               "Pass timings over {} s, {} frames: {} ms of passes in a {} ms span, {} ms between frames",
               new Object[]{
                  String.format(Locale.ROOT, "%.1f", seconds),
                  framesSummed,
                  millis(passTicks, frames),
                  millis(spanTicks, frames),
                  String.format(Locale.ROOT, "%.2f", betweenFrames)
               }
            );
         List<Entry<String, PassTimings.Row>> sorted = new ArrayList<>(rows.entrySet());
         sorted.sort((a, b) -> Long.compare(b.getValue().ticks, a.getValue().ticks));
         double total = Math.max(1L, passTicks);
         int shown = 0;
         long restTicks = 0L;
         int restLabels = 0;

         for (Entry<String, PassTimings.Row> entry : sorted) {
            PassTimings.Row row = entry.getValue();
            if (shown < 24) {
               Velorium.logger()
                  .info("  {} ms {}%  x{}  {}", new Object[]{millis(row.ticks, frames), percent(row.ticks, total), perFrame(row.count, frames), entry.getKey()});
               shown++;
            } else {
               restTicks += row.ticks;
               restLabels++;
            }
         }

         if (restLabels > 0) {
            Velorium.logger().info("  {} ms {}%  {} other labels", new Object[]{millis(restTicks, frames), percent(restTicks, total), restLabels});
         }

         if (framesDropped > 0L || framesOverflowed > 0L) {
            Velorium.logger().info("  {} frames dropped unanswered, {} overflowed {} passes", new Object[]{framesDropped, framesOverflowed, 256});
         }
      }

      printSpread();
      printMissedMaps();
      rows.clear();
      framesSummed = 0L;
      framesDropped = 0L;
      framesOverflowed = 0L;
      passTicks = 0L;
      spanTicks = 0L;
      frameEnds = 0L;
      lastReport = now;
   }

   private static String millis(long ticks, double frames) {
      return String.format(Locale.ROOT, "%7.3f", (double)ticks * nanosPerTick / 1000000.0 / frames);
   }

   private static String percent(long ticks, double total) {
      return String.format(Locale.ROOT, "%5.1f", 100.0 * ticks / total);
   }

   private static String perFrame(long count, double frames) {
      return String.format(Locale.ROOT, "%-5.1f", count / frames);
   }

   private static final class Frame {
      final int slot;
      final String[] labels = new String[256];
      int count;
      boolean open;
      boolean overflow;
      Supplier<String> openLabel;

      Frame(int slot) {
         this.slot = slot;
      }
   }

   private static final class Row {
      long ticks;
      long count;
   }
}
