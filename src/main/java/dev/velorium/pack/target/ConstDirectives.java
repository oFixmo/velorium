package dev.velorium.pack.target;

import dev.velorium.pack.source.IncludeExpander;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ConstDirectives {
   private static final String[] TYPES = new String[]{"int", "float", "vec2", "ivec3", "vec4", "bool"};

   private ConstDirectives() {
   }

   public static List<ConstDirectives.Directive> read(IncludeExpander.ExpandedUnit unit) {
      List<ConstDirectives.Directive> found = new ArrayList<>();
      List<String> lines = unit.lines();

      for (int index = 0; index < lines.size(); index++) {
         if (unit.isLive(index)) {
            parse(lines.get(index), index).ifPresent(found::add);
         }
      }

      return List.copyOf(found);
   }

   public static Optional<ConstDirectives.Directive> readLine(String line) {
      return parse(line, -1);
   }

   private static Optional<ConstDirectives.Directive> parse(String line, int number) {
      if (line.contains("const") && line.contains("=") && line.contains(";")) {
         String rest = line.trim();
         if (!rest.startsWith("const")) {
            return Optional.empty();
         } else {
            rest = rest.substring("const".length());
            if (!startsWithSpace(rest)) {
               return Optional.empty();
            } else {
               rest = rest.trim();
               String type = null;

               for (String candidate : TYPES) {
                  if (rest.startsWith(candidate)) {
                     type = candidate;
                     rest = rest.substring(candidate.length());
                     break;
                  }
               }

               if (type != null && startsWithSpace(rest)) {
                  int equals = rest.indexOf(61);
                  if (equals < 0) {
                     return Optional.empty();
                  } else {
                     String name = rest.substring(0, equals).trim();
                     if (!isWord(name)) {
                        return Optional.empty();
                     } else {
                        String tail = rest.substring(equals + 1);
                        int semicolon = tail.indexOf(59);
                        return semicolon < 0
                           ? Optional.empty()
                           : Optional.of(new ConstDirectives.Directive(type, name, tail.substring(0, semicolon).trim(), number));
                     }
                  }
               } else {
                  return Optional.empty();
               }
            }
         }
      } else {
         return Optional.empty();
      }
   }

   private static boolean startsWithSpace(String text) {
      return !text.isEmpty() && Character.isWhitespace(text.charAt(0));
   }

   private static boolean isWord(String text) {
      if (text.isEmpty()) {
         return false;
      } else {
         for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (!Character.isDigit(character) && !Character.isAlphabetic(character) && character != '_') {
               return false;
            }
         }

         return true;
      }
   }

   public record Directive(String type, String name, String value, int line) {
   }
}
