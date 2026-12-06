package dev.velorium.pack.option;

import java.util.List;

public record PackOption(
   String name, PackOption.Kind kind, String defaultText, List<String> values, boolean defaultOff, String constType, String declaredIn, int line
) {
   public PackOption(
      String name, PackOption.Kind kind, String defaultText, List<String> values, boolean defaultOff, String constType, String declaredIn, int line
   ) {
      values = List.copyOf(values);
      this.name = name;
      this.kind = kind;
      this.defaultText = defaultText;
      this.values = values;
      this.defaultOff = defaultOff;
      this.constType = constType;
      this.declaredIn = declaredIn;
      this.line = line;
   }

   public boolean hasValueList() {
      return !this.values.isEmpty();
   }

   public static enum Kind {
      TOGGLE,
      VALUE,
      CONST;
   }
}
