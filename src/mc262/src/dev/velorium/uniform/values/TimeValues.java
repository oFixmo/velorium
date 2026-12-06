package dev.velorium.uniform.values;

import dev.velorium.uniform.UniformCatalog;
import dev.velorium.uniform.UniformShape;
import dev.velorium.uniform.WorldState;
import java.time.LocalDateTime;

public final class TimeValues {
   private static final int SECONDS_PER_DAY = 86400;
   private static final TimeValues.WallClock WALL_CLOCK = new TimeValues.WallClock();

   private TimeValues() {
   }

   public static void register(UniformCatalog.Builder builder) {
      builder.add("frameCounter", UniformShape.INT, (world, out) -> out.set(world.frameCounter()));
      builder.add("frameTime", UniformShape.FLOAT, (world, out) -> out.set(world.frameTime()));
      builder.add("frameTimeCounter", UniformShape.FLOAT, (world, out) -> out.set(world.frameTimeCounter()));
      builder.add("worldTime", UniformShape.INT, (world, out) -> out.set((int)world.worldTime()));
      builder.add("worldDay", UniformShape.INT, (world, out) -> out.set((int)world.worldDay()));
      builder.add("moonPhase", UniformShape.INT, (world, out) -> out.set(world.moonPhase()));
      builder.add("currentDate", UniformShape.IVEC3, (world, out) -> {
         LocalDateTime now = WALL_CLOCK.at(world);
         out.set(now.getYear(), now.getMonthValue(), now.getDayOfMonth());
      });
      builder.add("currentTime", UniformShape.IVEC3, (world, out) -> {
         LocalDateTime now = WALL_CLOCK.at(world);
         out.set(now.getHour(), now.getMinute(), now.getSecond());
      });
      builder.add("currentYearTime", UniformShape.IVEC2, (world, out) -> {
         LocalDateTime now = WALL_CLOCK.at(world);
         int elapsed = (now.getDayOfYear() - 1) * 86400 + now.getHour() * 3600 + now.getMinute() * 60 + now.getSecond();
         out.set(elapsed, now.toLocalDate().lengthOfYear() * 86400 - elapsed);
      });
   }

   private static final class WallClock {
      private int lastFrame = -1;
      private LocalDateTime sampled = LocalDateTime.now();

      private LocalDateTime at(WorldState world) {
         if (world.frameCounter() != this.lastFrame) {
            this.lastFrame = world.frameCounter();
            this.sampled = LocalDateTime.now();
         }

         return this.sampled;
      }
   }
}
