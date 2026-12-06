package dev.velorium.glsl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

final class TokenStream implements Iterable<GlslLexer.Token> {
   private static final int MAX_STATEMENT_TOKENS = 4096;
   private final List<GlslLexer.Token> tokens;
   private int functionEndFor = -1;
   private int functionEndAt;
   private int[] lineTable;

   TokenStream(List<GlslLexer.Token> tokens) {
      this.tokens = new ArrayList<>(tokens);
   }

   int size() {
      return this.tokens.size();
   }

   GlslLexer.Token get(int index) {
      return this.tokens.get(index);
   }

   @Override
   public Iterator<GlslLexer.Token> iterator() {
      return Collections.unmodifiableList(this.tokens).iterator();
   }

   String join() {
      return GlslLexer.join(this.tokens);
   }

   void naming(int index) {
      this.set(index, this.tokens.get(index).naming());
   }

   void insertTokens(List<TokenStream.Insertion> insertions) {
      if (!insertions.isEmpty()) {
         this.functionEndFor = -1;
         this.lineTable = null;
         List<TokenStream.Insertion> ordered = new ArrayList<>(insertions);
         ordered.sort(Comparator.comparingInt(TokenStream.Insertion::at));
         List<GlslLexer.Token> rebuilt = new ArrayList<>(this.tokens.size() + ordered.size());
         int next = 0;

         for (int at = 0; at <= this.tokens.size(); at++) {
            while (next < ordered.size() && ordered.get(next).at() == at) {
               rebuilt.add(ordered.get(next).token());
               next++;
            }

            if (at < this.tokens.size()) {
               rebuilt.add(this.tokens.get(at));
            }
         }

         this.tokens.clear();
         this.tokens.addAll(rebuilt);
      }
   }

   void insertClosings(List<TokenStream.Closing> closings) {
      if (!closings.isEmpty()) {
         this.functionEndFor = -1;
         this.lineTable = null;
         closings.sort(Comparator.comparingInt(TokenStream.Closing::at));
         List<GlslLexer.Token> rebuilt = new ArrayList<>(this.tokens.size() + closings.size());
         int next = 0;

         for (int at = 0; at <= this.tokens.size(); at++) {
            int first = next;

            while (next < closings.size() && closings.get(next).at() == at) {
               next++;
            }

            for (int closing = next - 1; closing >= first; closing--) {
               TokenStream.Closing one = closings.get(closing);
               rebuilt.add(new GlslLexer.Token(GlslLexer.Kind.RAW, one.text(), one.directive()));
            }

            if (at < this.tokens.size()) {
               rebuilt.add(this.tokens.get(at));
            }
         }

         this.tokens.clear();
         this.tokens.addAll(rebuilt);
      }
   }

   void replace(int index, String text) {
      this.set(index, this.tokens.get(index).as(text));
   }

   void inject(int index, String text) {
      this.set(index, new GlslLexer.Token(GlslLexer.Kind.RAW, text, this.tokens.get(index).directive()));
   }

   void blank(int index) {
      if (index >= 0) {
         this.set(index, GlslLexer.Token.BLANK);
      }
   }

   void blankRange(int start, int end) {
      for (int index = start; index <= end; index++) {
         if (this.tokens.get(index).kind() != GlslLexer.Kind.NEWLINE) {
            this.set(index, blanked(this.tokens.get(index)));
         }
      }
   }

   void blankDirective(int hash) {
      for (int index = hash; index < this.tokens.size(); index++) {
         if (this.tokens.get(index).kind() == GlslLexer.Kind.NEWLINE) {
            return;
         }

         this.set(index, blanked(this.tokens.get(index)));
      }
   }

   private static GlslLexer.Token blanked(GlslLexer.Token token) {
      int breaks = breaks(token.text());
      return breaks == 0 ? GlslLexer.Token.BLANK : new GlslLexer.Token(GlslLexer.Kind.SPACE, "\n".repeat(breaks), token.directive());
   }

   private void set(int index, GlslLexer.Token token) {
      this.functionEndFor = -1;
      if (breaks(this.tokens.get(index).text()) != breaks(token.text())) {
         this.lineTable = null;
      }

      this.tokens.set(index, token);
   }

   private static int breaks(String text) {
      int breaks = 0;

      for (int at = 0; at < text.length(); at++) {
         if (text.charAt(at) == '\n') {
            breaks++;
         }
      }

      return breaks;
   }

   int significantAfter(int index) {
      if (index < 0) {
         return -1;
      } else {
         boolean directive = this.tokens.get(index).directive() != null;

         for (int scan = index + 1; scan < this.tokens.size(); scan++) {
            GlslLexer.Token token = this.tokens.get(scan);
            if (!token.trivia()) {
               if (token.kind() != GlslLexer.Kind.NEWLINE) {
                  return scan;
               }

               if (directive) {
                  return -1;
               }
            }
         }

         return -1;
      }
   }

   int macroNameAfter(int hash) {
      boolean keywordSeen = false;

      for (int scan = hash + 1; scan < this.tokens.size(); scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() == GlslLexer.Kind.NEWLINE) {
            return -1;
         }

         if (!token.trivia()) {
            if (keywordSeen) {
               return token.kind() == GlslLexer.Kind.IDENTIFIER ? scan : -1;
            }

            keywordSeen = true;
         }
      }

      return -1;
   }

   int significantBefore(int index) {
      for (int scan = index - 1; scan >= 0; scan--) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (!token.trivia() && token.kind() != GlslLexer.Kind.NEWLINE) {
            return token.directive() == null ? scan : -1;
         }
      }

      return -1;
   }

   int[] lineNumbers() {
      if (this.lineTable != null) {
         return this.lineTable;
      } else {
         int[] lines = new int[this.tokens.size()];
         int line = 0;

         for (int index = 0; index < this.tokens.size(); index++) {
            lines[index] = line;
            line += breaks(this.tokens.get(index).text());
         }

         this.lineTable = lines;
         return lines;
      }
   }

   int callOpener(int index) {
      int next = this.significantAfter(index);
      return next >= 0 && this.tokens.get(next).operator("(") ? next : -1;
   }

   int matchingBracket(int open) {
      if (open < 0) {
         return -1;
      } else {
         String opening = this.tokens.get(open).text();

         String closing = switch (opening) {
            case "(" -> ")";
            case "{" -> "}";
            default -> "]";
         };
         int depth = 0;

         for (int scan = open; scan < this.tokens.size(); scan++) {
            GlslLexer.Token token = this.tokens.get(scan);
            if (token.kind() == GlslLexer.Kind.OPERATOR) {
               if (token.operator(opening)) {
                  depth++;
               } else if (token.operator(closing)) {
                  if (--depth == 0) {
                     return scan;
                  }
               }
            }
         }

         return -1;
      }
   }

   int functionEnd(int parameters) {
      if (parameters == this.functionEndFor) {
         return this.functionEndAt;
      } else {
         int end = this.walkFunctionEnd(parameters);
         this.functionEndFor = parameters;
         this.functionEndAt = end;
         return end;
      }
   }

   private int walkFunctionEnd(int parameters) {
      int close = this.matchingBracket(parameters);
      int brace = close < 0 ? -1 : this.significantAfter(close);
      if (brace >= 0 && this.tokens.get(brace).operator("{")) {
         int end = this.matchingBracket(brace);
         return end < 0 ? this.tokens.size() - 1 : end;
      } else {
         return close < 0 ? this.tokens.size() - 1 : close;
      }
   }

   int statementStart(int index) {
      int limit = Math.max(0, index - 4096);
      int start = -1;

      for (int scan = index - 1; scan >= limit; scan--) {
         GlslLexer.Token token = this.tokens.get(scan);
         boolean boundary = token.kind() == GlslLexer.Kind.HASH
            || token.directive() != null
            || token.operator(";")
            || token.operator("{")
            || token.operator("}");
         if (boundary) {
            start = scan + 1;
            break;
         }
      }

      if (start < 0) {
         if (limit > 0) {
            return -1;
         }

         start = 0;
      }

      while (start < index) {
         GlslLexer.Token token = this.tokens.get(start);
         if (!token.trivia() && token.kind() != GlslLexer.Kind.NEWLINE) {
            break;
         }

         start++;
      }

      return start;
   }

   int statementEnd(int index) {
      int depth = 0;
      int last = Math.min(this.tokens.size(), index + 4096);

      for (int scan = index; scan < last; scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (token.kind() == GlslLexer.Kind.OPERATOR && token.directive() == null) {
            String text = token.text();
            if (text.equals("(") || text.equals("[")) {
               depth++;
            } else if (!text.equals(")") && !text.equals("]")) {
               if (depth == 0 && text.equals("{")) {
                  return -1;
               }

               if (depth == 0 && text.equals(";")) {
                  return scan;
               }
            } else {
               depth--;
            }
         }
      }

      return -1;
   }

   List<Integer> significantRange(int start, int end) {
      List<Integer> found = new ArrayList<>();

      for (int scan = start; scan <= end; scan++) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (!token.trivia() && token.kind() != GlslLexer.Kind.NEWLINE) {
            found.add(scan);
         }
      }

      return found;
   }

   record Closing(int at, String text, String directive) {
   }

   record Insertion(int at, GlslLexer.Token token) {
   }
}
