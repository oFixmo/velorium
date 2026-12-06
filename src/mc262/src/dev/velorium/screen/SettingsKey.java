package dev.velorium.screen;

import dev.velorium.HostReport;
import dev.velorium.IrisBeside;
import dev.velorium.Velorium;
import dev.velorium.render.PackChoice;
import dev.velorium.settings.PackFile;
import dev.velorium.settings.PackSession;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class SettingsKey {
   public static final Category CATEGORY = new Category(Identifier.fromNamespaceAndPath("velorium", "keybinds"));
   public static final KeyMapping OPEN = new KeyMapping("key.velorium.open_settings", 12, CATEGORY);
   public static final KeyMapping RELOAD = new KeyMapping("key.velorium.reload_pack", 21, CATEGORY);
   public static final KeyMapping TOGGLE = new KeyMapping("key.velorium.toggle_shaders", 14, CATEGORY);
   public static final KeyMapping HUD = new KeyMapping("key.velorium.toggle_hud", 11, CATEGORY);
   private static final String IRIS_SCREEN_KEY = "iris.keybind.shaderPackSelection";

   private SettingsKey() {
   }

   public static void beforeTick() {
      if (IrisBeside.installed() && !HostReport.otherBackend()) {
         KeyMapping iris = sharedIrisKey();
         if (iris != null) {
            drain(iris);
         }
      }
   }

   public static void poll() {
      if (HostReport.otherBackend()) {
         drain(OPEN);
         drain(RELOAD);
         drain(TOGGLE);
         drain(HUD);
      } else if (drain(OPEN)) {
         Minecraft minecraft = Minecraft.getInstance();
         minecraft.gui.setScreen(PackScreens.open(minecraft.gui.screen()));
      } else if (drain(TOGGLE)) {
         toggle();
      } else if (drain(HUD)) {
         VeloriumHud.toggle();
      } else {
         if (drain(RELOAD)) {
            reload();
         }
      }
   }

   @Nullable
   private static KeyMapping sharedIrisKey() {
      KeyMapping iris = KeyMapping.get("iris.keybind.shaderPackSelection");
      return iris != null && iris.same(OPEN) ? iris : null;
   }

   private static boolean drain(KeyMapping key) {
      if (!key.consumeClick()) {
         return false;
      } else {
         while (key.consumeClick()) {
         }

         return true;
      }
   }

   private static void reload() {
      PackChoice.reload(directory());
      say(
         PackChoice.lastError()
            .map(reason -> Component.translatable("options.velorium.reload_failed", new Object[]{reason}).withStyle(ChatFormatting.RED))
            .orElseGet(() -> Component.translatable("options.velorium.pack_reloaded"))
      );
   }

   private static void toggle() {
      Path directory = directory();
      Path file = PackChoice.packFile(directory);

      boolean enabled;
      try {
         PackFile onDisk = PackFile.read(file);
         enabled = !onDisk.enabled();
         PackFile.write(file, onDisk.withEnabled(enabled));
      } catch (RuntimeException | IOException var5) {
         Velorium.logger().error("Velorium could not write {}", file, var5);
         say(Component.translatable("options.velorium.toggle_failed", new Object[]{String.valueOf(var5.getMessage())}).withStyle(ChatFormatting.RED));
         return;
      }

      PackChoice.reload(directory);
      if (!enabled) {
         say(Component.translatable("options.velorium.shaders_turned_off"));
      } else {
         PackFile asked = PackChoice.askedFor();
         MutableComponent refused = refusal(asked);
         if (refused == null) {
            say(Component.translatable("options.velorium.shaders_toggled", new Object[]{asked.name()}));
         } else {
            turnBackOff(directory, file);
            say(refused);
         }
      }
   }

   @Nullable
   private static MutableComponent refusal(PackFile asked) {
      if (PackChoice.noPackWanted() || !asked.wantsPack() || asked.namesNone()) {
         return Component.translatable("options.velorium.no_pack").withStyle(ChatFormatting.YELLOW);
      } else {
         return PackChoice.packMissing()
            ? Component.translatable("options.velorium.pack_missing", new Object[]{asked.name()}).withStyle(ChatFormatting.RED)
            : PackChoice.lastError()
               .map(reason -> Component.translatable("options.velorium.toggle_failed", new Object[]{reason}).withStyle(ChatFormatting.RED))
               .orElse(null);
      }
   }

   private static void turnBackOff(Path directory, Path file) {
      try {
         PackFile.write(file, PackFile.read(file).withEnabled(false));
      } catch (RuntimeException | IOException var3) {
         Velorium.logger().error("Velorium could not write {}", file, var3);
         return;
      }

      PackChoice.reload(directory);
   }

   private static Path directory() {
      return PackChoice.session().map(PackSession::gameDirectory).orElseGet(() -> Velorium.platform().gameDirectory());
   }

   private static void say(MutableComponent said) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player != null) {
         minecraft.player.sendSystemMessage(said);
      }
   }
}
