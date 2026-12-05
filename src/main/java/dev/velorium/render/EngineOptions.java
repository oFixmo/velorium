package dev.velorium.render;

import dev.velorium.Velorium;
import dev.velorium.pack.option.OptionValue;
import dev.velorium.pack.program.ChainFilter;
import dev.velorium.pack.target.ChainPlan;
import dev.velorium.settings.PackSession;
import dev.velorium.settings.SettingsLayers;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class EngineOptions {
   private static final String SEED_KEY = "seed";
   private static final String PASSES_KEY = "passes";
   private static final String SCREEN_KEY = "screen";
   private static final String ON_PACKS = "packs";
   private static final String ON_SETTINGS = "settings";
   static final String DUMP_KEY = "dump";
   private static final String TERRAIN_KEY = "terrain";
   private static final String SHADOW_KEY = "shadow";
   private static final String CHAIN_KEY = "chain";
   private static final String SKY_KEY = "sky";
   private static final String ENTITIES_KEY = "entities";
   private static final String HAND_KEY = "hand";
   private static final String CLOUDS_KEY = "clouds";
   private static final String WEATHER_KEY = "weather";
   private static final String PARTICLES_KEY = "particles";
   private static final Set<String> RESERVED = Set.of(
      "profile", "seed", "passes", "screen", "dump", "terrain", "chain", "shadow", "sky", "entities", "hand", "clouds", "weather", "particles"
   );

   private EngineOptions() {
   }

   static EngineOptions.Read take(Map<String, OptionValue> chosen) {
      return new EngineOptions.Read(
         asked(chosen.remove("seed"), "seed", true),
         filterOf(chosen.remove("passes")),
         packsFirst(chosen.remove("screen")),
         named(chosen.remove("dump")),
         asked(chosen.remove("terrain"), "terrain", true),
         asked(chosen.remove("chain"), "chain", true),
         asked(chosen.remove("shadow"), "shadow", true),
         asked(chosen.remove("sky"), "sky", true),
         asked(chosen.remove("entities"), "entities", true),
         asked(chosen.remove("hand"), "hand", true),
         asked(chosen.remove("clouds"), "clouds", true),
         asked(chosen.remove("weather"), "weather", true),
         asked(chosen.remove("particles"), "particles", true)
      );
   }

   static void announceForced(Path gameDirectory, PackSession opened) {
      Path file = SettingsLayers.file(gameDirectory);
      List<String> settings = opened.forced().keySet().stream().filter(name -> !RESERVED.contains(name) && opened.declared().contains(name)).toList();
      List<String> reserved = opened.forced().keySet().stream().filter(RESERVED::contains).toList();
      List<String> unknown = opened.forced().keySet().stream().filter(name -> !RESERVED.contains(name) && !opened.declared().contains(name)).toList();
      if (!settings.isEmpty()) {
         Velorium.logger().info("Forcing {} pack settings from {}: {}", new Object[]{settings.size(), file, settings});
      }

      if (!reserved.isEmpty()) {
         Velorium.logger().info("{} lines of {} name this engine rather than a setting of the pack: {}", new Object[]{reserved.size(), file, reserved});
      }

      unknown.forEach(
         name -> Velorium.logger()
            .warn(
               "'{}={}' in {} names neither a line this engine reads nor a setting {} declares, so it forces nothing and the pack keeps its own defaults. A setting is applied where the pack declares it, and this one has no declaration to apply it to",
               new Object[]{name, opened.forced().get(name).asText(), file, opened.packFileName()}
            )
      );
   }

   static void announceEntitiesOff(Path gameDirectory) {
      Velorium.logger()
         .info(
            "{}=off, so the game draws its own entities and the scene seed carries them in, already lit and already tone mapped. The glint an enchantment puts over what they hold or wear goes back with them, this switch carrying the two halves of it that are drawn in the world. Remove that line from {} to have the pack draw them, which is the default",
            "entities",
            SettingsLayers.file(gameDirectory)
         );
   }

   static void announceHandOff(Path gameDirectory) {
      Velorium.logger()
         .info(
            "{}=off, so the player's own hand stays where the game draws it, after the pack's chain: painted over the finished image by the game's own shader, absent from every gbuffer and from every depth a composite reads, and the glint over what it holds with it. Remove that line from {} to have it drawn inside the level with the pack's two hand programs, which is the default",
            "hand",
            SettingsLayers.file(gameDirectory)
         );
   }

   static void announceCloudsOff(Path gameDirectory) {
      Velorium.logger()
         .info(
            "{}=off in {}, so the game draws its own clouds and the full screen layer carries them in flat. The pack's own clouds directive goes unread with them, which for most of the corpus means the game's clouds are drawn over the ones the pack draws itself",
            "clouds",
            SettingsLayers.file(gameDirectory)
         );
   }

   static void announceWeatherOff(Path gameDirectory) {
      Velorium.logger()
         .info(
            "{}=off in {}, so the game draws its own rain and snow with its own shader, into its own target and lit as the game lights them. The pack's own weather directive goes unread with them, so a pack that draws its own curtain gets the game's back in front of it",
            "weather",
            SettingsLayers.file(gameDirectory)
         );
   }

   static void announceChainOff() {
      Velorium.logger()
         .info(
            "{}=off, so nothing of the chain is drawn and the game keeps its own image. The pack is still read, which is what lets a terrain program be judged on its own",
            "chain"
         );
   }

   private static ChainFilter filterOf(OptionValue value) {
      if (value == null) {
         return ChainFilter.ALL;
      } else {
         String text = value.isBoolean() ? (value.asBoolean() ? "" : "0") : value.text();
         ChainFilter filter = ChainFilter.parse(text);
         if (filter.equals(ChainFilter.ALL) && !text.isBlank()) {
            Velorium.logger().warn("'{}={}' is neither a count nor a list of program names, so the whole chain runs", "passes", text);
         } else if (!filter.equals(ChainFilter.ALL)) {
            Velorium.logger().info("Running only part of the chain, {}={}", "passes", text);
         }

         return filter;
      }
   }

   private static boolean packsFirst(OptionValue value) {
      if (value == null) {
         return true;
      } else {
         String text = value.asText().trim().toLowerCase(Locale.ROOT);
         if ("settings".equals(text)) {
            return false;
         } else {
            if (!"packs".equals(text)) {
               Velorium.logger()
                  .warn(
                     "'{}={}' is neither {} nor {}, so the settings screen opens on the pack list", new Object[]{"screen", value.asText(), "packs", "settings"}
                  );
            }

            return true;
         }
      }
   }

   private static boolean asked(OptionValue value, String key, boolean byDefault) {
      if (value == null) {
         return byDefault;
      } else if (value.isBoolean()) {
         return value.asBoolean();
      } else {
         String text = value.asText().trim().toLowerCase(Locale.ROOT);
         if (text.equals("on") || text.equals("true") || text.equals("1")) {
            return true;
         } else if (!text.equals("off") && !text.equals("false") && !text.equals("0")) {
            Velorium.logger()
               .warn("'{}={}' is neither on nor off, so this line is ignored and {} stays {}", new Object[]{key, value.asText(), key, byDefault ? "on" : "off"});
            return byDefault;
         } else {
            return false;
         }
      }
   }

   private static String named(OptionValue value) {
      return value == null ? "" : value.asText().trim().toLowerCase(Locale.ROOT);
   }

   record Read(
      boolean seed,
      ChainFilter passes,
      boolean packsFirst,
      String dump,
      boolean terrain,
      boolean chain,
      boolean shadow,
      boolean sky,
      boolean entities,
      boolean hand,
      boolean clouds,
      boolean weather,
      boolean particles
   ) {
      ChainPlan.Families families() {
         return new ChainPlan.Families(this.terrain, this.entities, this.particles, this.seed);
      }
   }
}
