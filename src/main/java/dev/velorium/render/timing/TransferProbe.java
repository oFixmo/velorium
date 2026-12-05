package dev.velorium.render.timing;

import dev.velorium.Velorium;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;

public final class TransferProbe {
   private static final boolean PROPERTY = Boolean.getBoolean("velorium.transferInPass");
   private static final String ARM_FILE = "transfer-in-pass";
   private static final long REPORT_NANOS = 10000000000L;
   private static final int CALLER_FRAMES = 5;
   private static final StackWalker WALKER = StackWalker.getInstance();
   private static final Map<String, int[]> COUNTS = new HashMap<>();
   private static Boolean armed;
   private static boolean announced;
   private static long lastReport;

   private TransferProbe() {
   }

   public static void seen(String call, Supplier<String> open) {
      if (armed()) {
         if (!announced) {
            announced = true;
            lastReport = System.nanoTime();
            Velorium.logger()
               .warn(
                  "Transfer probe armed by velorium/{}: a buffer or texture transfer, a colour or depth clear or a pass opening recorded while a render pass is open is named here",
                  "transfer-in-pass"
               );
         }

         if (open != null) {
            String caller = WALKER.walk(
               frames -> frames.filter(frame -> outside(frame.getClassName()))
                  .limit(5L)
                  .map(frame -> simple(frame.getClassName()) + "." + frame.getMethodName())
                  .collect(Collectors.joining(" <- "))
            );
            String key = call + " inside \"" + open.get() + "\" from " + caller;
            int[] count = COUNTS.get(key);
            if (count == null) {
               count = new int[1];
               COUNTS.put(key, count);
               Velorium.logger().warn("Transfer inside an open pass: {}", key);
            }

            count[0]++;
            long now = System.nanoTime();
            if (now - lastReport >= 10000000000L) {
               lastReport = now;
               COUNTS.forEach((name, n) -> Velorium.logger().info("Transfer inside an open pass, {} times so far: {}", n[0], name));
            }
         }
      }
   }

   private static boolean armed() {
      if (PROPERTY) {
         return true;
      } else {
         if (armed == null) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.gameDirectory == null) {
               return false;
            }

            armed = Files.isRegularFile(minecraft.gameDirectory.toPath().resolve("velorium").resolve("transfer-in-pass"));
         }

         return armed;
      }
   }

   private static boolean outside(String className) {
      return !className.startsWith("com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder")
         && !className.startsWith("com.mojang.renderpearl.api.commands.CommandEncoder")
         && !className.startsWith("dev.velorium.render.timing.TransferProbe")
         && !className.startsWith("java.");
   }

   private static String simple(String className) {
      int dot = className.lastIndexOf(46);
      return dot < 0 ? className : className.substring(dot + 1);
   }
}
