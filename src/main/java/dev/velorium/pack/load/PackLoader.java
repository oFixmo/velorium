package dev.velorium.pack.load;

import dev.velorium.pack.option.OptionIndex;
import dev.velorium.pack.option.SettingSet;
import dev.velorium.pack.program.ProgramResolver;
import dev.velorium.pack.program.ProgramSet;
import dev.velorium.pack.source.DimensionSet;
import dev.velorium.pack.source.ExpansionStats;
import dev.velorium.pack.source.IncludeExpander;
import dev.velorium.pack.source.ShaderPackSource;
import dev.velorium.pack.source.ShaderProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

public final class PackLoader {
   public static final String DIRECTORY_NAME = "shaderpacks";
   private static final Comparator<String> BY_NAME = String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

   private PackLoader() {
   }

   public static ShaderProperties properties(Path packPath) throws IOException {
      ShaderProperties var2;
      try (ShaderPackSource source = ShaderPackSource.open(packPath)) {
         var2 = ShaderProperties.parse(source);
      }

      return var2;
   }

   public static LoadedPack load(Path packPath) throws IOException {
      long start = System.nanoTime();

      LoadedPack var20;
      try (ShaderPackSource source = ShaderPackSource.open(packPath)) {
         DimensionSet dimensions = DimensionSet.discover(source);
         ShaderProperties properties = ShaderProperties.parse(source);
         OptionIndex options = source.options();
         ProgramSet programs = ProgramSet.enumerate(source, dimensions);
         PackStats stats = PackStats.measure(source, options);
         SettingSet settings = SettingSet.defaults();
         Set<String> disabled = properties.switchedOff(settings.globalDefines(options), options);
         ProgramResolver resolved = ProgramResolver.resolve(programs, dimensions, Set.of());
         IncludeExpander expander = IncludeExpander.forTheReport(source, settings);
         ExpansionStats expansion = ExpansionStats.NONE;
         int expanded = 0;

         for (ProgramSet.ProgramKey key : programs.keys()) {
            Path file = source.file(key.file()).orElse(null);
            if (file != null) {
               expansion = expansion.plus(expander.expand(file).stats());
               expanded++;
            }
         }

         var20 = new LoadedPack(
            source.packName(),
            source.isZip(),
            dimensions,
            properties,
            options,
            programs,
            resolved,
            stats,
            expansion,
            expanded,
            expander.looseDirectives(),
            Set.copyOf(disabled),
            source.caseInsensitiveHits(),
            (System.nanoTime() - start) / 1000000L
         );
      }

      return var20;
   }

   public static Path directory(Path gameDirectory) {
      return gameDirectory.resolve("shaderpacks");
   }

   public static List<Path> candidates(Path gameDirectory) throws IOException {
      Path directory = directory(gameDirectory);
      if (!Files.isDirectory(directory)) {
         return List.of();
      } else {
         List var4;
         try (Stream<Path> entries = Files.list(directory)) {
            List<Path> found = new ArrayList<>(entries.filter(PackLoader::looksLikeAPack).toList());
            found.sort(Comparator.comparing(path -> withoutFormatting(path.getFileName().toString()), BY_NAME));
            var4 = List.copyOf(found);
         }

         return var4;
      }
   }

   private static String withoutFormatting(String name) {
      StringBuilder kept = new StringBuilder(name.length());

      for (int i = 0; i < name.length(); i++) {
         if (name.charAt(i) == 167) {
            i++;
         } else {
            kept.append(name.charAt(i));
         }
      }

      return kept.toString();
   }

   public static boolean looksLikeAPack(Path entry) {
      if (Files.isDirectory(entry)) {
         return true;
      } else {
         Path name = entry.getFileName();
         return name != null && name.toString().toLowerCase(Locale.ROOT).endsWith(".zip");
      }
   }
}
