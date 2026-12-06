package dev.velorium.screen;

import dev.velorium.HostReport;
import dev.velorium.Velorium;
import dev.velorium.render.PackChain;
import dev.velorium.render.PackChoice;
import dev.velorium.settings.PackSession;
import dev.velorium.sodium.ShadowTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

public final class VeloriumDebugEntry implements DebugScreenEntry {
   public static final Identifier ID = Identifier.fromNamespaceAndPath("velorium", "velorium");
   private static final Identifier GROUP = Identifier.fromNamespaceAndPath("velorium", "name");
   private static final String PREFIX = "[Velorium] ";
   private static PackSession profiledSession;
   private static String profileLine = "";

   public void display(DebugScreenDisplayer displayer, @Nullable Level level, @Nullable LevelChunk clientChunk, @Nullable LevelChunk serverChunk) {
      if (!HostReport.otherBackend()) {
         displayer.addToGroup(GROUP, "[Velorium] Version: " + Velorium.platform().modVersion());
         PackChain.compilingWords().ifPresent(words -> displayer.addToGroup(GROUP, "[Velorium] " + words.getString()));
         PackChoice.session().ifPresentOrElse(session -> {
            displayer.addToGroup(GROUP, "[Velorium] Shaderpack: " + session.packFileName());
            displayer.addToGroup(GROUP, profileLine(session));
            if (level != null) {
               shadowLines(displayer);
            }
         }, () -> displayer.addToGroup(GROUP, "[Velorium] " + undrawnLine()));
      }
   }

   private static String profileLine(PackSession session) {
      if (session != profiledSession) {
         profiledSession = session;
         profileLine = "[Velorium] " + session.profileInfo();
      }

      return profileLine;
   }

   private static void shadowLines(DebugScreenDisplayer displayer) {
      ShadowTerrain.Walk walk = ShadowTerrain.lastWalk();
      int drawn = walk == null ? 0 : walk.drawn();
      int total = walk == null ? 0 : walk.total();
      displayer.addToGroup(GROUP, "[Velorium] Shadows: C: " + drawn + "/" + total + " D: " + Minecraft.getInstance().options.getEffectiveRenderDistance());
   }

   private static String undrawnLine() {
      if (PackChoice.noPackWanted()) {
         return "Shaders are disabled";
      } else {
         return PackChoice.packMissing()
            ? "Shaderpack: " + PackChoice.askedFor().name() + " (missing from the folder)"
            : PackChoice.lastError().map(error -> "Shaderpack refused: " + error).orElse("Shaderpack: none");
      }
   }
}
