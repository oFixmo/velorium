package dev.velorium.pack.program;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

public record ChainFilter(List<String> only, List<String> without, int limit) {
   public static final ChainFilter ALL = new ChainFilter(List.of(), -1);
   private static final Pattern NAME = Pattern.compile("[A-Za-z_]\\w*");

   public ChainFilter(List<String> only, List<String> without, int limit) {
      only = List.copyOf(only);
      without = List.copyOf(without);
      this.only = only;
      this.without = without;
      this.limit = limit;
   }

   public ChainFilter(List<String> only, int limit) {
      this(only, List.of(), limit);
   }

   public static ChainFilter parse(String text) {
      if (text == null) {
         return ALL;
      } else {
         String trimmed = text.trim();
         if (trimmed.isEmpty()) {
            return ALL;
         } else if (trimmed.chars().allMatch(Character::isDigit)) {
            try {
               return new ChainFilter(List.of(), Integer.parseInt(trimmed));
            } catch (NumberFormatException var8) {
               return ALL;
            }
         } else {
            List<String> names = new ArrayList<>();

            for (String token : trimmed.split(",", 0)) {
               String name = token.trim();
               if (!NAME.matcher(name).matches()) {
                  return ALL;
               }

               names.add(name);
            }

            return names.isEmpty() ? ALL : new ChainFilter(names, -1);
         }
      }
   }

   public ChainFilter without(Collection<String> programs) {
      if (programs.isEmpty()) {
         return this;
      } else {
         List<String> refused = new ArrayList<>(this.without);
         programs.stream().filter(name -> !refused.contains(name)).forEach(refused::add);
         return new ChainFilter(this.only, refused, this.limit);
      }
   }

   public boolean refuses(String bareName) {
      return this.without.contains(bareName);
   }

   public boolean accepts(String bareName, int rank) {
      if (this.refuses(bareName)) {
         return false;
      } else {
         return !this.only.isEmpty() ? this.only.contains(bareName) : this.limit < 0 || rank < this.limit;
      }
   }
}
