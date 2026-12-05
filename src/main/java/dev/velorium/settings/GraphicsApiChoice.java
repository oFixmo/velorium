package dev.velorium.settings;

import dev.velorium.Velorium;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.Minecraft;

public enum GraphicsApiChoice {
   VULKAN("vulkan"),
   OPENGL("opengl"),
   GAME("game");

   public static final GraphicsApiChoice DEFAULT = VULKAN;
   private static final String FILE = "graphics-api.txt";
   private final String word;

   private GraphicsApiChoice(String word) {
      this.word = word;
   }

   public String word() {
      return this.word;
   }

   public static GraphicsApiChoice read() {
      Path file = file();

      String asked;
      try {
         if (!Files.isRegularFile(file)) {
            return DEFAULT;
         }

         asked = Files.readString(file, StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
      } catch (RuntimeException | IOException var6) {
         return DEFAULT;
      }

      for (GraphicsApiChoice choice : values()) {
         if (choice.word.equals(asked)) {
            return choice;
         }
      }

      Velorium.logger().warn("velorium/{} says \"{}\", which is not one of vulkan, opengl or game, so the default is used", "graphics-api.txt", asked);
      return DEFAULT;
   }

   public static void write(Path gameDirectory, GraphicsApiChoice choice) {
      Path file = gameDirectory.resolve("velorium").resolve("graphics-api.txt");

      try {
         Files.createDirectories(file.getParent());
         Files.writeString(file, choice.word + "\n", StandardCharsets.UTF_8);
      } catch (RuntimeException | IOException var4) {
         Velorium.logger().error("Velorium could not write the graphics API choice to {}", file, var4);
      }
   }

   private static Path file() {
      Minecraft minecraft = Minecraft.getInstance();
      Path directory = minecraft == null ? null : minecraft.gameDirectory.toPath();
      return directory == null ? Path.of("velorium", "graphics-api.txt") : directory.resolve("velorium").resolve("graphics-api.txt");
   }
}
