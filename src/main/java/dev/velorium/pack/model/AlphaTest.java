package dev.velorium.pack.model;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;

public record AlphaTest(AlphaTest.Function function, float reference) {
   public static final AlphaTest OFF = new AlphaTest(AlphaTest.Function.ALWAYS, 0.0F);
   public static final AlphaTest CUTOUT = new AlphaTest(AlphaTest.Function.GREATER, 0.5F);
   public static final AlphaTest ONE_TENTH = new AlphaTest(AlphaTest.Function.GREATER, 0.1F);
   public static final AlphaTest NON_ZERO = new AlphaTest(AlphaTest.Function.GREATER, 1.0E-4F);

   public static Optional<AlphaTest> parse(String raw) {
      String value = raw.trim();
      if (!value.equalsIgnoreCase("off") && !value.equalsIgnoreCase("false")) {
         String[] parts = value.split(" ", -1);
         if (parts.length < 2) {
            return Optional.empty();
         } else {
            String name = parts[0].startsWith("GL_") ? parts[0].substring(3) : parts[0];

            try {
               return Optional.of(new AlphaTest(AlphaTest.Function.valueOf(name.toUpperCase(Locale.ROOT)), Float.parseFloat(parts[1])));
            } catch (IllegalArgumentException var5) {
               return Optional.empty();
            }
         }
      } else {
         return Optional.of(OFF);
      }
   }

   public boolean tests() {
      return this.function != AlphaTest.Function.ALWAYS;
   }

   public String discard(String alpha) {
      if (this.function == AlphaTest.Function.ALWAYS) {
         return "";
      } else {
         return this.function == AlphaTest.Function.NEVER
            ? "discard;"
            : "if (!(" + alpha + " " + this.function.operator + " " + this.literal() + ")) { discard; }";
      }
   }

   private String literal() {
      String plain = new BigDecimal(Float.toString(this.reference)).toPlainString();
      return plain.indexOf(46) < 0 ? plain + ".0" : plain;
   }

   public static enum Function {
      NEVER(null),
      LESS("<"),
      EQUAL("=="),
      LEQUAL("<="),
      GREATER(">"),
      NOTEQUAL("!="),
      GEQUAL(">="),
      ALWAYS(null);

      private final String operator;

      private Function(String operator) {
         this.operator = operator;
      }
   }
}
