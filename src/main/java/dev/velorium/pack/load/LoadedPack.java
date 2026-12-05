package dev.velorium.pack.load;

import dev.velorium.pack.option.OptionIndex;
import dev.velorium.pack.program.ProgramResolver;
import dev.velorium.pack.program.ProgramSet;
import dev.velorium.pack.source.DimensionSet;
import dev.velorium.pack.source.ExpansionStats;
import dev.velorium.pack.source.ShaderProperties;
import java.util.List;
import java.util.Set;

public record LoadedPack(
   String packName,
   boolean fromZip,
   DimensionSet dimensions,
   ShaderProperties properties,
   OptionIndex options,
   ProgramSet programs,
   ProgramResolver resolved,
   PackStats stats,
   ExpansionStats expansion,
   int expandedUnits,
   List<String> looseDirectives,
   Set<String> disabledPrograms,
   int caseInsensitiveHits,
   long loadMillis
) {
}
