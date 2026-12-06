package dev.velorium.pack.load;

import dev.velorium.Velorium;
import dev.velorium.pack.option.PackOption;
import dev.velorium.pack.program.ProgramSet;
import dev.velorium.pack.source.ShaderProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class PackReport {
   private static final String PREFIX = "[pack] ";
   private static final int SAMPLE = 8;

   private PackReport() {
   }

   public static void log(LoadedPack pack) {
      Velorium.logger().info("{}{}", "[pack] ", PackStats.tsvHeader());
      Velorium.logger().info("{}{}", "[pack] ", pack.stats().tsvLine(pack.packName()));
      detail(pack);
   }

   public static void couldNotRead(String name, Exception cause) {
      Velorium.logger().warn("{}{} could not be read, so there is no report of it", new Object[]{"[pack] ", name, cause});
   }

   private static void detail(LoadedPack pack) {
      PackStats stats = pack.stats();
      ProgramSet programs = pack.programs();
      Velorium.logger()
         .info(
            "{}{}: {} in {} ms, {} files{}",
            new Object[]{
               "[pack] ",
               pack.packName(),
               pack.fromZip() ? "zip" : "directory",
               pack.loadMillis(),
               stats.files(),
               pack.caseInsensitiveHits() == 0 ? "" : ", " + pack.caseInsensitiveHits() + " resolved ignoring case"
            }
         );
      Velorium.logger().info("{}  files by extension {}", "[pack] ", stats.filesByExtension());
      Velorium.logger().info("{}  stage files {}, shared bodies {}", new Object[]{"[pack] ", stats.stageFiles(), stats.includeFiles()});
      Velorium.logger()
         .info(
            "{}  programs recognised {} across {}, by stage {}, {} distinct names",
            new Object[]{"[pack] ", programs.count(), programs.countByDimension(), programs.countByStage(), programs.distinctNames()}
         );
      Velorium.logger()
         .info(
            "{}  options {}: toggle {}, value {}, const {}, commented out {}, with a value list {}",
            new Object[]{
               "[pack] ",
               pack.options().count(),
               pack.options().countByKind(PackOption.Kind.TOGGLE),
               pack.options().countByKind(PackOption.Kind.VALUE),
               pack.options().countByKind(PackOption.Kind.CONST),
               pack.options().disabledCount(),
               pack.options().withValueListCount()
            }
         );
      Velorium.logger()
         .info(
            "{}  dimensions {}{}",
            new Object[]{"[pack] ", pack.dimensions().names(), pack.dimensions().hasDimensionProperties() ? ", declared in dimension.properties" : ""}
         );
      ShaderProperties properties = pack.properties();
      if (properties.present()) {
         Velorium.logger()
            .info(
               "{}  shaders.properties: {} directives, {} continuations, {} profiles, {} custom uniforms, {} screen tokens, {} sliders, {} blend directives, {} programs switched off",
               new Object[]{
                  "[pack] ",
                  properties.directiveCount(),
                  properties.continuationCount(),
                  properties.profiles().size(),
                  properties.customUniformTypes().size(),
                  properties.screenTokens().size(),
                  properties.sliders().size(),
                  properties.blendCount(),
                  pack.disabledPrograms().size()
               }
            );
         logIfAny("  keys not read", properties.ignoredPrefixes());
      } else {
         Velorium.logger().info("{}  no shaders.properties", "[pack] ");
      }

      List<String> places = new ArrayList<>();
      places.add("");
      places.addAll(pack.dimensions().names());

      for (String place : places) {
         if (!pack.resolved().resolutions(place).isEmpty()) {
            Velorium.logger()
               .info(
                  "{}  {}: {} programs served directly, {} through a fallback, {} not served",
                  new Object[]{
                     "[pack] ",
                     place.isEmpty() ? "(root)" : place,
                     pack.resolved().directCount(place),
                     pack.resolved().inheritedCount(place),
                     pack.resolved().unservedCount(place)
                  }
               );
         }
      }

      Velorium.logger().info("{}  expansion of {} units: {}", new Object[]{"[pack] ", pack.expandedUnits(), pack.expansion()});
      if (!pack.expansion().clean()) {
         Velorium.logger().warn("{}  expansion did not come out clean, see the counters above", "[pack] ");
      }

      pack.looseDirectives().forEach(loose -> Velorium.logger().warn("{}  directive read as the reference reads it: {}", "[pack] ", loose));
      logIfAny("  ignored directories", programs.skippedDirectories());
      logIfAny("  unrecognised program names", programs.skippedNames());
      if (!pack.options().caseCollisions().isEmpty()) {
         Velorium.logger().warn("{}  settings differing only by case: {}", "[pack] ", pack.options().caseCollisions());
      }
   }

   private static void logIfAny(String label, Map<String, Integer> counts) {
      if (!counts.isEmpty()) {
         String sample = counts.entrySet().stream().limit(8L).map(entry -> entry.getKey() + " x" + entry.getValue()).reduce((a, b) -> a + ", " + b).orElse("");
         Velorium.logger().info("{}{} {}: {}{}", new Object[]{"[pack] ", label, counts.size(), sample, counts.size() > 8 ? ", ..." : ""});
      }
   }
}
