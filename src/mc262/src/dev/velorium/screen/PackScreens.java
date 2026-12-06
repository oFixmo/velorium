package dev.velorium.screen;

import dev.velorium.HostReport;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public final class PackScreens {
   private PackScreens() {
   }

   public static Screen open(@Nullable Screen parent) {
      return (Screen)(HostReport.otherBackend() ? new BackendPlaceholder(parent) : new SettingsScreen(parent));
   }
}
