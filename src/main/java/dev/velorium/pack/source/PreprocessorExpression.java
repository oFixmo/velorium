package dev.velorium.pack.source;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

public final class PreprocessorExpression {
   private static final int MAX_RESOLUTION_DEPTH = 8;
   private static final int MAX_NESTING_DEPTH = 64;
   private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/");
   private static final Pattern LINE_COMMENT = Pattern.compile("//.*");
   private final List<String> tokens;
   private final Map<String, String> defines;
   private final int depth;
   private int position;
   private int nesting;
   private boolean failed;
   private boolean malformed;
   private boolean fractional;

   private PreprocessorExpression(List<String> tokens, Map<String, String> defines, int depth) {
      this.tokens = tokens;
      this.defines = defines;
      this.depth = depth;
   }

   public static Optional<Boolean> evaluate(String expression, Map<String, String> defines) {
      return decide(expression, defines).taken();
   }

   public static PreprocessorExpression.Verdict decide(String expression, Map<String, String> defines) {
      PreprocessorExpression.Reading read = read(expression, defines, 0);
      return new PreprocessorExpression.Verdict(read.value().map(PreprocessorExpression.Scalar::truth), read.fractional());
   }

   private static PreprocessorExpression.Reading read(String expression, Map<String, String> defines, int depth) {
      if (depth > 8) {
         return new PreprocessorExpression.Reading(Optional.empty(), false);
      } else {
         List<String> tokens = tokenise(stripComments(expression));
         if (tokens.isEmpty()) {
            return new PreprocessorExpression.Reading(Optional.empty(), false);
         } else {
            PreprocessorExpression parser = new PreprocessorExpression(tokens, defines, depth);
            PreprocessorExpression.Scalar result = parser.logicalOr();
            return !parser.failed && !parser.malformed && parser.position >= tokens.size()
               ? new PreprocessorExpression.Reading(Optional.of(result), parser.fractional)
               : new PreprocessorExpression.Reading(Optional.empty(), parser.fractional);
         }
      }
   }

   private static String stripComments(String expression) {
      return LINE_COMMENT.matcher(BLOCK_COMMENT.matcher(expression).replaceAll(" ")).replaceAll("");
   }

   private static List<String> tokenise(String text) {
      List<String> tokens = new ArrayList<>();
      int i = 0;

      while (i < text.length()) {
         char c = text.charAt(i);
         if (Character.isWhitespace(c)) {
            i++;
         } else if (!Character.isLetter(c) && c != '_') {
            if (!Character.isDigit(c)) {
               if (i + 1 < text.length() && isTwoCharacterOperator(text.substring(i, i + 2))) {
                  tokens.add(text.substring(i, i + 2));
                  i += 2;
               } else {
                  tokens.add(String.valueOf(c));
                  i++;
               }
            } else {
               int start = i;

               while (i < text.length() && isNumberPart(text.charAt(i))) {
                  i++;
               }

               tokens.add(text.substring(start, i));
            }
         } else {
            int start = i;

            while (i < text.length() && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
               i++;
            }

            tokens.add(text.substring(start, i));
         }
      }

      return tokens;
   }

   private static boolean isNumberPart(char c) {
      return Character.isLetterOrDigit(c) || c == '.';
   }

   private static boolean isTwoCharacterOperator(String pair) {
      return switch (pair) {
         case "&&", "||", "==", "!=", "<=", ">=", "<<", ">>" -> true;
         default -> false;
      };
   }

   private String peek() {
      return this.position < this.tokens.size() ? this.tokens.get(this.position) : null;
   }

   private boolean accept(String token) {
      if (token.equals(this.peek())) {
         this.position++;
         return true;
      } else {
         return false;
      }
   }

   private PreprocessorExpression.Scalar logicalOr() {
      PreprocessorExpression.Scalar left = this.logicalAnd();

      while (this.accept("||")) {
         boolean decided = this.failed;
         PreprocessorExpression.Scalar right = this.logicalAnd();
         if (left.truth()) {
            this.failed = decided;
         }

         left = PreprocessorExpression.Scalar.of(left.truth() || right.truth());
      }

      return left;
   }

   private PreprocessorExpression.Scalar logicalAnd() {
      PreprocessorExpression.Scalar left = this.bitwiseOr();

      while (this.accept("&&")) {
         boolean decided = this.failed;
         PreprocessorExpression.Scalar right = this.bitwiseOr();
         if (!left.truth()) {
            this.failed = decided;
         }

         left = PreprocessorExpression.Scalar.of(left.truth() && right.truth());
      }

      return left;
   }

   private PreprocessorExpression.Scalar bitwiseOr() {
      PreprocessorExpression.Scalar left;
      for (left = this.bitwiseXor(); "|".equals(this.peek()); left = this.bits(left, this.bitwiseXor(), "|")) {
         this.position++;
      }

      return left;
   }

   private PreprocessorExpression.Scalar bitwiseXor() {
      PreprocessorExpression.Scalar left = this.bitwiseAnd();

      while (this.accept("^")) {
         left = this.bits(left, this.bitwiseAnd(), "^");
      }

      return left;
   }

   private PreprocessorExpression.Scalar bitwiseAnd() {
      PreprocessorExpression.Scalar left;
      for (left = this.equality(); "&".equals(this.peek()); left = this.bits(left, this.equality(), "&")) {
         this.position++;
      }

      return left;
   }

   private PreprocessorExpression.Scalar bits(PreprocessorExpression.Scalar left, PreprocessorExpression.Scalar right, String operator) {
      if (left.integral() && right.integral()) {
         long a = left.whole();
         long b = right.whole();

         return PreprocessorExpression.Scalar.of(switch (operator) {
            case "|" -> a | b;
            case "^" -> a ^ b;
            default -> a & b;
         });
      } else {
         this.failed = true;
         return PreprocessorExpression.Scalar.of(0L);
      }
   }

   private PreprocessorExpression.Scalar equality() {
      PreprocessorExpression.Scalar left = this.relational();

      while (true) {
         while (!this.accept("==")) {
            if (!this.accept("!=")) {
               return left;
            }

            left = PreprocessorExpression.Scalar.of(compare(left, this.relational()) != 0);
         }

         left = PreprocessorExpression.Scalar.of(compare(left, this.relational()) == 0);
      }
   }

   private PreprocessorExpression.Scalar relational() {
      PreprocessorExpression.Scalar left = this.shift();

      while (true) {
         while (!this.accept("<=")) {
            if (this.accept(">=")) {
               left = PreprocessorExpression.Scalar.of(compare(left, this.shift()) >= 0);
            } else if (this.accept("<")) {
               left = PreprocessorExpression.Scalar.of(compare(left, this.shift()) < 0);
            } else {
               if (!this.accept(">")) {
                  return left;
               }

               left = PreprocessorExpression.Scalar.of(compare(left, this.shift()) > 0);
            }
         }

         left = PreprocessorExpression.Scalar.of(compare(left, this.shift()) <= 0);
      }
   }

   private static int compare(PreprocessorExpression.Scalar left, PreprocessorExpression.Scalar right) {
      return left.integral() && right.integral() ? Long.compare(left.whole(), right.whole()) : Double.compare(left.number(), right.number());
   }

   private PreprocessorExpression.Scalar shift() {
      PreprocessorExpression.Scalar left = this.additive();

      while (true) {
         while (!this.accept("<<")) {
            if (!this.accept(">>")) {
               return left;
            }

            left = this.shiftBy(left, this.additive(), false);
         }

         left = this.shiftBy(left, this.additive(), true);
      }
   }

   private PreprocessorExpression.Scalar shiftBy(PreprocessorExpression.Scalar left, PreprocessorExpression.Scalar places, boolean up) {
      if (left.integral() && places.integral() && places.whole() >= 0L && places.whole() <= 63L) {
         return PreprocessorExpression.Scalar.of(up ? left.whole() << (int)places.whole() : left.whole() >> (int)places.whole());
      } else {
         this.failed = true;
         return PreprocessorExpression.Scalar.of(0L);
      }
   }

   private PreprocessorExpression.Scalar additive() {
      PreprocessorExpression.Scalar left = this.multiplicative();

      while (true) {
         while (!this.accept("+")) {
            if (!this.accept("-")) {
               return left;
            }

            PreprocessorExpression.Scalar right = this.multiplicative();
            left = left.integral() && right.integral()
               ? PreprocessorExpression.Scalar.of(left.whole() - right.whole())
               : PreprocessorExpression.Scalar.fraction(left.number() - right.number());
         }

         PreprocessorExpression.Scalar right = this.multiplicative();
         left = left.integral() && right.integral()
            ? PreprocessorExpression.Scalar.of(left.whole() + right.whole())
            : PreprocessorExpression.Scalar.fraction(left.number() + right.number());
      }
   }

   private PreprocessorExpression.Scalar multiplicative() {
      PreprocessorExpression.Scalar left = this.unary();

      while (true) {
         while (!this.accept("*")) {
            if (this.accept("/")) {
               left = this.divide(left, this.unary(), false);
            } else {
               if (!this.accept("%")) {
                  return left;
               }

               left = this.divide(left, this.unary(), true);
            }
         }

         PreprocessorExpression.Scalar right = this.unary();
         left = left.integral() && right.integral()
            ? PreprocessorExpression.Scalar.of(left.whole() * right.whole())
            : PreprocessorExpression.Scalar.fraction(left.number() * right.number());
      }
   }

   private PreprocessorExpression.Scalar divide(PreprocessorExpression.Scalar left, PreprocessorExpression.Scalar right, boolean remainder) {
      if (!right.truth()) {
         this.failed = true;
         return PreprocessorExpression.Scalar.of(0L);
      } else if (left.integral() && right.integral()) {
         long a = left.whole();
         long b = right.whole();
         if (a == Long.MIN_VALUE && b == -1L) {
            this.failed = true;
            return PreprocessorExpression.Scalar.of(0L);
         } else {
            return PreprocessorExpression.Scalar.of(remainder ? a % b : a / b);
         }
      } else if (remainder) {
         this.failed = true;
         return PreprocessorExpression.Scalar.of(0L);
      } else {
         return PreprocessorExpression.Scalar.fraction(left.number() / right.number());
      }
   }

   private PreprocessorExpression.Scalar unary() {
      String token = this.peek();
      if (token != null && isPrefix(token)) {
         this.position++;
         if (++this.nesting > 64) {
            this.malformed = true;
            return PreprocessorExpression.Scalar.of(0L);
         } else {
            PreprocessorExpression.Scalar value = this.unary();
            this.nesting--;
            switch (token) {
               case "!":
                  return PreprocessorExpression.Scalar.of(!value.truth());
               case "-":
                  return value.integral() ? PreprocessorExpression.Scalar.of(-value.whole()) : PreprocessorExpression.Scalar.fraction(-value.number());
               case "~":
                  if (!value.integral()) {
                     this.failed = true;
                     return PreprocessorExpression.Scalar.of(0L);
                  }

                  return PreprocessorExpression.Scalar.of(~value.whole());
               default:
                  return value;
            }
         }
      } else {
         return this.primary();
      }
   }

   private static boolean isPrefix(String token) {
      return switch (token) {
         case "!", "-", "+", "~" -> true;
         default -> false;
      };
   }

   private PreprocessorExpression.Scalar primary() {
      String token = this.peek();
      if (token == null) {
         this.malformed = true;
         return PreprocessorExpression.Scalar.of(0L);
      } else if (this.accept("(")) {
         if (++this.nesting > 64) {
            this.malformed = true;
            return PreprocessorExpression.Scalar.of(0L);
         } else {
            PreprocessorExpression.Scalar value = this.logicalOr();
            this.nesting--;
            if (!this.accept(")")) {
               this.malformed = true;
            }

            return value;
         }
      } else {
         this.position++;
         if (token.equals("defined")) {
            return this.definedOperator();
         } else if (isIdentifier(token)) {
            PreprocessorExpression.Reading read = resolve(token, this.defines, this.depth + 1);
            this.fractional = this.fractional | read.fractional();
            return read.value().orElse(PreprocessorExpression.Scalar.of(0L));
         } else {
            Optional<PreprocessorExpression.Scalar> number = parseNumber(token);
            if (number.isEmpty()) {
               this.malformed = true;
               return PreprocessorExpression.Scalar.of(0L);
            } else {
               this.fractional = this.fractional | !number.get().integral();
               return number.get();
            }
         }
      }
   }

   private PreprocessorExpression.Scalar definedOperator() {
      boolean parenthesised = this.accept("(");
      String name = this.peek();
      if (name != null && isIdentifier(name)) {
         this.position++;
         if (parenthesised && !this.accept(")")) {
            this.malformed = true;
            return PreprocessorExpression.Scalar.of(0L);
         } else {
            return PreprocessorExpression.Scalar.of(this.defines.containsKey(name));
         }
      } else {
         this.malformed = true;
         return PreprocessorExpression.Scalar.of(0L);
      }
   }

   private static PreprocessorExpression.Reading resolve(String name, Map<String, String> defines, int depth) {
      if (depth > 8) {
         return new PreprocessorExpression.Reading(Optional.of(PreprocessorExpression.Scalar.of(0L)), false);
      } else {
         String value = defines.get(name);
         if (value != null && !value.isBlank()) {
            String trimmed = value.trim();
            Optional<PreprocessorExpression.Scalar> number = parseNumber(trimmed);
            if (number.isPresent()) {
               return new PreprocessorExpression.Reading(number, !number.get().integral());
            } else if (isIdentifier(trimmed)) {
               return resolve(trimmed, defines, depth + 1);
            } else {
               PreprocessorExpression.Reading read = read(trimmed, defines, depth + 1);
               return new PreprocessorExpression.Reading(Optional.of(read.value().orElse(PreprocessorExpression.Scalar.of(1L))), read.fractional());
            }
         } else {
            return new PreprocessorExpression.Reading(Optional.of(PreprocessorExpression.Scalar.of(defines.containsKey(name))), false);
         }
      }
   }

   private static boolean isIdentifier(String token) {
      return !token.isEmpty() && (Character.isLetter(token.charAt(0)) || token.charAt(0) == '_')
         ? token.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == 95)
         : false;
   }

   private static Optional<PreprocessorExpression.Scalar> parseNumber(String token) {
      boolean hexadecimal = token.length() > 2 && (token.startsWith("0x") || token.startsWith("0X"));
      String suffixes = hexadecimal ? "uUlL" : "uUlLfF";
      String text = token;

      while (!text.isEmpty() && suffixes.indexOf(text.charAt(text.length() - 1)) >= 0) {
         text = text.substring(0, text.length() - 1);
      }

      if (text.isEmpty()) {
         return Optional.empty();
      } else {
         try {
            if (hexadecimal) {
               return Optional.of(PreprocessorExpression.Scalar.of(Long.parseLong(text.substring(2), 16)));
            } else {
               return text.indexOf(46) < 0 && text.indexOf(101) < 0 && text.indexOf(69) < 0
                  ? Optional.of(PreprocessorExpression.Scalar.of(Long.parseLong(text)))
                  : Optional.of(PreprocessorExpression.Scalar.fraction(Double.parseDouble(text)));
            }
         } catch (NumberFormatException var5) {
            return Optional.empty();
         }
      }
   }

   private record Reading(Optional<PreprocessorExpression.Scalar> value, boolean fractional) {
   }

   private record Scalar(double number, long whole, boolean integral) {
      static PreprocessorExpression.Scalar of(long value) {
         return new PreprocessorExpression.Scalar(value, value, true);
      }

      static PreprocessorExpression.Scalar of(boolean truth) {
         return of(truth ? 1L : 0L);
      }

      static PreprocessorExpression.Scalar fraction(double value) {
         return new PreprocessorExpression.Scalar(value, (long)value, false);
      }

      boolean truth() {
         return this.integral ? this.whole != 0L : this.number != 0.0;
      }
   }

   public record Verdict(Optional<Boolean> taken, boolean fractional) {
   }
}
