package dev.velorium.pack.model;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

public final class TargetName {
   public static final int MAX_TARGETS = 32;
   private static final String PREFIX = "colortex";
   private static final String IMAGE_PREFIX = "colorimg";
   private static final List<String> LEGACY = List.of("gcolor", "gdepth", "gnormal", "composite", "gaux1", "gaux2", "gaux3", "gaux4");

   private TargetName() {
   }

   public static OptionalInt index(String name) {
      int legacy = LEGACY.indexOf(name);
      if (legacy >= 0) {
         return OptionalInt.of(legacy);
      } else if (!name.startsWith("colortex")) {
         return OptionalInt.empty();
      } else {
         String digits = name.substring("colortex".length());
         if (!digits.isEmpty() && digits.length() <= 2 && digits.chars().allMatch(Character::isDigit)) {
            int index = Integer.parseInt(digits);
            return index < 32 ? OptionalInt.of(index) : OptionalInt.empty();
         } else {
            return OptionalInt.empty();
         }
      }
   }

   public static OptionalInt imageIndex(String name) {
      if (!name.startsWith("colorimg")) {
         return OptionalInt.empty();
      } else {
         String digits = name.substring("colorimg".length());
         if (!digits.isEmpty() && digits.length() <= 2 && digits.chars().allMatch(Character::isDigit)) {
            int index = Integer.parseInt(digits);
            return index < 32 ? OptionalInt.of(index) : OptionalInt.empty();
         } else {
            return OptionalInt.empty();
         }
      }
   }

   public static String canonical(int index) {
      return "colortex" + index;
   }

   public static Optional<String> legacyAlias(int index) {
      return index >= 0 && index < LEGACY.size() ? Optional.of(LEGACY.get(index)) : Optional.empty();
   }

   public static Optional<TargetName.Suffixed> split(String directiveName) {
      if (!directiveName.startsWith("colortex")) {
         for (int index = 0; index < LEGACY.size(); index++) {
            String alias = LEGACY.get(index);
            if (directiveName.startsWith(alias) && directiveName.length() > alias.length()) {
               return Optional.of(new TargetName.Suffixed(index, directiveName.substring(alias.length())));
            }
         }

         return Optional.empty();
      } else {
         int cursor = "colortex".length();

         while (cursor < directiveName.length() && Character.isDigit(directiveName.charAt(cursor))) {
            cursor++;
         }

         OptionalInt indexx = index(directiveName.substring(0, cursor));
         return !indexx.isEmpty() && cursor != directiveName.length()
            ? Optional.of(new TargetName.Suffixed(indexx.getAsInt(), directiveName.substring(cursor)))
            : Optional.empty();
      }
   }

   public static String bareName(String program) {
      int slash = program.lastIndexOf(47);
      return slash < 0 ? program : program.substring(slash + 1);
   }

   public record Suffixed(int index, String suffix) {
   }
}
