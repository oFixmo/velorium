package dev.velorium.pack.source;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

public final class SourceMentions {
   private static final String PASTING = "##";
   private final Set<String> found;
   private final boolean pasting;

   private SourceMentions(Set<String> found, boolean pasting) {
      this.found = Set.copyOf(found);
      this.pasting = pasting;
   }

   public static SourceMentions of(ShaderPackSource source, Set<String> names) throws IOException {
      Set<String> found = new LinkedHashSet<>();
      boolean pasting = false;

      for (Path file : source.sourceFiles()) {
         for (String line : source.readLines(file)) {
            if (line.contains("##")) {
               pasting = true;
            }

            for (String name : names) {
               if (line.contains(name)) {
                  found.add(name);
               }
            }
         }

         if (found.size() == names.size() && pasting) {
            break;
         }
      }

      if (found.size() == names.size()) {
         return new SourceMentions(found, pasting);
      } else {
         for (Path file : source.otherFiles()) {
            String text = source.searchableText(file);

            for (String namex : names) {
               if (text.contains(namex)) {
                  found.add(namex);
               }
            }

            if (found.size() == names.size()) {
               break;
            }
         }

         return new SourceMentions(found, pasting);
      }
   }

   public static SourceMentions unread() {
      return new SourceMentions(Set.of(), true);
   }

   public boolean maybe(String name) {
      return this.pasting || this.found.contains(name);
   }
}
