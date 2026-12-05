package dev.velorium.glsl;

import java.util.ArrayList;
import java.util.List;

public final class GlslLexer {
   private static final String[] OPERATORS = new String[128];

   private GlslLexer() {
   }

   public static List<GlslLexer.Token> lex(String source) {
      List<GlslLexer.Token> tokens = new ArrayList<>();
      int index = 0;
      int length = source.length();

      while (index < length) {
         char c = source.charAt(index);
         if (c == '\n' || c == '\r') {
            int end = index + 1;
            if (c == '\r' && end < length && source.charAt(end) == '\n') {
               end++;
            }

            tokens.add(new GlslLexer.Token(GlslLexer.Kind.NEWLINE, source.substring(index, end), null));
            index = end;
         } else if (c == '\\' && index + 1 < length && (source.charAt(index + 1) == '\n' || source.charAt(index + 1) == '\r')) {
            int end = index + 2;
            if (source.charAt(index + 1) == '\r' && end < length && source.charAt(end) == '\n') {
               end++;
            }

            tokens.add(new GlslLexer.Token(GlslLexer.Kind.SPACE, source.substring(index, end), null));
            index = end;
         } else if (c != ' ' && c != '\t' && c != '\f' && c != 11) {
            if (c == '/' && index + 1 < length && source.charAt(index + 1) == '/') {
               int end = index;

               while (end < length && source.charAt(end) != '\n' && source.charAt(end) != '\r') {
                  end++;
               }

               tokens.add(new GlslLexer.Token(GlslLexer.Kind.COMMENT, source.substring(index, end), null));
               index = end;
            } else if (c == '/' && index + 1 < length && source.charAt(index + 1) == '*') {
               int close = source.indexOf("*/", index + 2);
               int end = close < 0 ? length : close + 2;
               tokens.add(new GlslLexer.Token(GlslLexer.Kind.COMMENT, source.substring(index, end), null));
               index = end;
            } else if (!isDigit(c) && (c != '.' || index + 1 >= length || !isDigit(source.charAt(index + 1)))) {
               if (!isIdentifierStart(c)) {
                  tokens.add(new GlslLexer.Token(GlslLexer.Kind.OPERATOR, c < OPERATORS.length ? OPERATORS[c] : String.valueOf(c), null));
                  index++;
               } else {
                  int end = index;

                  while (end < length && isIdentifierPart(source.charAt(end))) {
                     end++;
                  }

                  tokens.add(new GlslLexer.Token(GlslLexer.Kind.IDENTIFIER, source.substring(index, end), null));
                  index = end;
               }
            } else {
               int end = numberEnd(source, index);
               tokens.add(new GlslLexer.Token(GlslLexer.Kind.NUMBER, source.substring(index, end), null));
               index = end;
            }
         } else {
            int end = index;

            while (end < length && isBlank(source.charAt(end))) {
               end++;
            }

            tokens.add(new GlslLexer.Token(GlslLexer.Kind.SPACE, source.substring(index, end), null));
            index = end;
         }
      }

      return markDirectives(tokens);
   }

   public static String join(List<GlslLexer.Token> tokens) {
      StringBuilder text = new StringBuilder();

      for (GlslLexer.Token token : tokens) {
         text.append(token.text());
      }

      return text.toString();
   }

   private static List<GlslLexer.Token> markDirectives(List<GlslLexer.Token> tokens) {
      List<GlslLexer.Token> marked = new ArrayList<>(tokens.size());
      boolean lineStart = true;
      int index = 0;

      while (index < tokens.size()) {
         GlslLexer.Token token = tokens.get(index);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            marked.add(token);
            lineStart = true;
            index++;
         } else if (token.trivia()) {
            marked.add(token);
            index++;
         } else if (lineStart && token.operator("#")) {
            int end = index;

            while (end < tokens.size() && tokens.get(end).kind() != GlslLexer.Kind.NEWLINE) {
               end++;
            }

            String name = "";

            for (int scan = index + 1; scan < end; scan++) {
               GlslLexer.Token candidate = tokens.get(scan);
               if (!candidate.trivia()) {
                  name = candidate.kind() == GlslLexer.Kind.IDENTIFIER ? candidate.text() : "";
                  break;
               }
            }

            marked.add(new GlslLexer.Token(GlslLexer.Kind.HASH, token.text(), name));

            for (int scanx = index + 1; scanx < end; scanx++) {
               GlslLexer.Token inside = tokens.get(scanx);
               marked.add(new GlslLexer.Token(inside.kind(), inside.text(), name));
            }

            index = end;
            lineStart = false;
         } else {
            marked.add(token);
            lineStart = false;
            index++;
         }
      }

      return marked;
   }

   private static int numberEnd(String source, int start) {
      int end = start;

      while (end < source.length()) {
         char c = source.charAt(end);
         if (!isIdentifierPart(c) && c != '.') {
            if (c != '+' && c != '-' || end <= start) {
               break;
            }

            char previous = source.charAt(end - 1);
            if (previous != 'e' && previous != 'E') {
               break;
            }

            end++;
         } else {
            end++;
         }
      }

      return end;
   }

   private static boolean isBlank(char c) {
      return c == ' ' || c == '\t' || c == '\f' || c == 11;
   }

   private static boolean isDigit(char c) {
      return c >= '0' && c <= '9';
   }

   private static boolean isIdentifierStart(char c) {
      return c == '_' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
   }

   private static boolean isIdentifierPart(char c) {
      return isIdentifierStart(c) || isDigit(c);
   }

   static {
      for (char c = 0; c < OPERATORS.length; c++) {
         OPERATORS[c] = String.valueOf(c);
      }
   }

   public static enum Kind {
      IDENTIFIER,
      NUMBER,
      OPERATOR,
      COMMENT,
      SPACE,
      NEWLINE,
      HASH,
      RAW;
   }

   public record Token(GlslLexer.Kind kind, String text, String directive, boolean macroName) {
      public static final GlslLexer.Token BLANK = new GlslLexer.Token(GlslLexer.Kind.SPACE, "", null);

      public Token(GlslLexer.Kind kind, String text, String directive) {
         this(kind, text, directive, false);
      }

      public boolean trivia() {
         return this.kind == GlslLexer.Kind.SPACE || this.kind == GlslLexer.Kind.COMMENT;
      }

      public boolean identifier(String name) {
         return this.kind == GlslLexer.Kind.IDENTIFIER && this.text.equals(name);
      }

      public boolean operator(String symbol) {
         return this.kind == GlslLexer.Kind.OPERATOR && this.text.equals(symbol);
      }

      public GlslLexer.Token as(String replacement) {
         return new GlslLexer.Token(this.kind, replacement, this.directive, this.macroName);
      }

      public GlslLexer.Token naming() {
         return new GlslLexer.Token(this.kind, this.text, this.directive, true);
      }
   }
}
