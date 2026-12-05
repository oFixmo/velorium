package dev.velorium;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.GpuDevice;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class HostReport {
   private static final String VULKAN = "Vulkan";
   private static final String UNKNOWN = "unknown";
   private static final String CHLORIDE_CONFIG = "config/chloride-client.toml";
   private static final String CHLORIDE_ID = "chloride";
   private static volatile boolean saidInWorld;
   private static final List<HostReport.Entry> CHLORIDE = List.of(
      new HostReport.Entry(
         "fastBlocks",
         "chests",
         "Chloride draws chests as static block models. That path is covered over by this engine's final pass, so chests go invisible with no other symptom. Set it to false to see them"
      ),
      new HostReport.Entry(
         "fastBlocks",
         "beds",
         "Chloride draws beds as static block models, and they go the way chests do: covered over by the final pass, invisible with no other symptom. Set it to false to see them"
      ),
      new HostReport.Entry(
         "culling",
         "tileEntities",
         "Chloride decides on its own which block entities are drawn, by distance. What it takes out is never handed to the pack, so a chest or a sign that is not there is this rather than anything the pack does. Set it to false to have them all"
      ),
      new HostReport.Entry(
         "culling",
         "entities",
         "Chloride decides on its own which entities are drawn, by distance, and this one governs every kind but the monsters. What it takes out is never handed to the pack either, so a boat, an item frame or a villager that is missing, or that appears as you walk towards it, is this. Set it to false to have them all"
      ),
      new HostReport.Entry(
         "culling",
         "monsters",
         "Chloride decides on its own which monsters are drawn, by a distance of their own. A zombie or a creeper takes this line rather than the one above, so it is the one to set to false when what is missing is a monster"
      )
   );

   private HostReport() {
   }

   public static String backend() {
      GpuDevice device = RenderSystem.tryGetDevice();
      return device == null ? "unknown" : device.getDeviceInfo().backendName();
   }

   public static boolean otherBackend() {
      String backend = backend();
      return !"unknown".equals(backend) && !"Vulkan".equals(backend);
   }

   public static void sayInWorld() {
      if (!saidInWorld) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft.player != null && minecraft.gui.screen() == null) {
            saidInWorld = true;
            if (otherBackend()) {
               if (!IrisBeside.draws()) {
                  minecraft.gui
                     .hud
                     .getChat()
                     .addClientSystemMessage(
                        Component.translatable(
                              "options.velorium.other_backend",
                              new Object[]{backend(), Component.translatable("options.graphicsApi"), Component.translatable("options.graphicsApi.vulkan")}
                           )
                           .withStyle(ChatFormatting.RED)
                     );
               }
            }
         }
      }
   }

   public static void say(Path gameDirectory) {
      sayBackend();
      if (Velorium.platform().isModLoaded("chloride")) {
         sayChloride(gameDirectory.resolve("config/chloride-client.toml"));
      }
   }

   private static void sayBackend() {
      if (otherBackend()) {
         if (IrisBeside.draws()) {
            Velorium.logger()
               .info(
                  "This game is running the {} backend with Iris installed, so Iris draws the packs and {} stands aside. Set Graphics API to \"Prefer Vulkan (Experimental)\" under Options, Video Settings, and restart to draw them with {} instead",
                  new Object[]{backend(), "Velorium", "Velorium"}
               );
         } else {
            Velorium.logger()
               .error(
                  "This game is running the {} backend and {}'s programs are translated for {} alone. The mod loads, and a pack it is asked for is neither read nor drawn: the game keeps its own image. Set Graphics API to \"Prefer Vulkan (Experimental)\" under Options, Video Settings, and restart. If it was already set there, either a launch argument forced this backend, which the game says higher up, or the Vulkan boot failed and the game fell back: the reason is in the lines the game logged before this one",
                  new Object[]{backend(), "Velorium", "Vulkan"}
               );
         }
      }
   }

   private static void sayChloride(Path file) {
      List<String> lines;
      try {
         if (!Files.isRegularFile(file)) {
            Velorium.logger()
               .warn(
                  "Chloride's own settings were not read: there is no file at {}. Some of them decide which blocks and which entities are drawn at all, before anything of the pack is asked",
                  file
               );
            return;
         }

         lines = Files.readAllLines(file);
      } catch (IOException var6) {
         Velorium.logger()
            .warn(
               "Chloride's own settings were not read: {} could not be opened. Some of them decide which blocks and which entities are drawn at all, before anything of the pack is asked",
               file,
               var6
            );
         return;
      }

      List<String> missing = new ArrayList<>();

      for (HostReport.Entry entry : CHLORIDE) {
         Boolean written = written(lines, entry.table(), entry.key());
         if (written == null) {
            missing.add(entry.name());
         } else if (written) {
            Velorium.logger().warn("{} is on in {}. {}", new Object[]{entry.name(), file, entry.cost()});
         }
      }

      if (!missing.isEmpty()) {
         Velorium.logger()
            .warn(
               "{} writes no line for {}, so whether Chloride is drawing what that governs was not established. It decides which blocks and which entities reach the pack at all",
               file,
               String.join(", ", missing)
            );
      }
   }

   private static Boolean written(List<String> lines, String table, String key) {
      String current = "";

      for (String raw : lines) {
         int hash = raw.indexOf(35);
         String line = (hash < 0 ? raw : raw.substring(0, hash)).trim();
         if (line.startsWith("[") && line.endsWith("]")) {
            current = line.substring(1, line.length() - 1).trim();
         } else {
            int equals = line.indexOf(61);
            if (current.equals(table) && equals >= 1 && line.substring(0, equals).trim().equals(key)) {
               String value = line.substring(equals + 1).trim();
               if (value.equals("true")) {
                  return Boolean.TRUE;
               }

               return value.equals("false") ? Boolean.FALSE : null;
            }
         }
      }

      return null;
   }

   private record Entry(String table, String key, String cost) {
      String name() {
         return "[" + this.table + "] " + this.key;
      }
   }
}
