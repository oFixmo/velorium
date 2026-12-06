package dev.velorium.glsl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class GeometryFold {
   private static final String RATE = "ofEdgeRate";
   private static final List<String> RATE_NAMES = List.of("ofEdgeRate", "ofAx", "ofAy", "ofBx", "ofBy", "ofXx", "ofXy", "ofYy");
   private static final Set<String> QUALIFIERS = Set.of("flat", "smooth", "noperspective", "centroid", "highp", "mediump", "lowp");
   private static final Set<String> RATE_OF = Set.of("float", "vec2", "vec3", "vec4");
   private static final Set<String> RATE_OVER = Set.of("vec2", "vec3", "vec4");
   private static final String[] EDGE = new String[]{
      "abs", "(", null, "[", null, "]", "-", null, "[", null, "]", ")", "/", "distance", "(", null, "[", null, "]", ",", null, "[", null, "]", ")"
   };
   private static final int RATE_TOKENS = 4 + 3 * EDGE.length + 4;

   private GeometryFold() {
   }

   public static GeometryFold.Result fold(String geometry, String fragment) {
      try {
         return new GeometryFold.Result(rewrite(new GeometryFold.Stage(new GeometryFold.Code(geometry)), new GeometryFold.Code(fragment)), null);
      } catch (GeometryFold.Refused var3) {
         return GeometryFold.Result.refused(var3.getMessage());
      }
   }

   private static String rewrite(GeometryFold.Stage stage, GeometryFold.Code code) throws GeometryFold.Refused {
      Set<String> spelled = new HashSet<>();

      for (GlslLexer.Token token : code.all) {
         if (token.kind() == GlslLexer.Kind.IDENTIFIER) {
            spelled.add(token.text());
         }
      }

      for (String name : stage.inputs.keySet()) {
         if (spelled.contains(name) && !name.equals(stage.copies.get(name))) {
            throw new GeometryFold.Refused("hands on " + name + ", a name the fragment stage already spells");
         }
      }

      for (String namex : RATE_NAMES) {
         if (spelled.contains(namex)) {
            throw new GeometryFold.Refused("would be folded under " + namex + ", a name the fragment stage already spells");
         }
      }

      Map<String, GeometryFold.Statement> declared = new HashMap<>();
      Set<String> twice = new HashSet<>();
      int main = -1;

      for (GeometryFold.Statement statement : code.fileScope()) {
         int start = statement.start();
         if (statement.body() < 0) {
            int storage = start;

            while (storage < statement.end() && QUALIFIERS.contains(code.text(storage))) {
               storage++;
            }

            if (code.is(storage, "in")
               && code.identifier(storage + 1)
               && code.identifier(storage + 2)
               && storage + 3 == statement.end()
               && declared.put(code.text(storage + 2), statement) != null) {
               twice.add(code.text(storage + 2));
            }
         } else if (code.join(start, statement.body() + 1).equals("void main ( ) {")) {
            if (main >= 0) {
               throw new GeometryFold.Refused("meets a fragment stage with two main functions");
            }

            main = start;
         }
      }

      if (main < 0) {
         throw new GeometryFold.Refused("meets a fragment stage whose main the fold cannot find");
      } else {
         Map<String, String> uniforms = code.uniforms();

         for (Entry<String, String> read : stage.reads.entrySet()) {
            if (!read.getValue().equals(uniforms.get(read.getKey()))) {
               throw new GeometryFold.Refused("reads " + read.getKey() + " before its loop, which the fragment stage does not declare as the same uniform");
            }
         }

         List<GeometryFold.Edit> edits = new ArrayList<>();
         StringBuilder copies = new StringBuilder();

         for (Entry<String, GeometryFold.Varying> output : stage.outputs.entrySet()) {
            String namexx = output.getKey();
            GeometryFold.Statement statementx = declared.get(namexx);
            if (statementx == null || twice.contains(namexx)) {
               throw new GeometryFold.Refused("hands on " + namexx + ", which the fragment stage does not declare once as a plain input");
            }

            int semicolon = statementx.end();
            String type = code.text(semicolon - 2);
            if (!type.equals(output.getValue().type())) {
               throw new GeometryFold.Refused("hands on " + namexx + " as a type the fragment stage does not read");
            }

            String input = stage.copies.get(namexx);
            if (!namexx.equals(input)) {
               if (input == null) {
                  edits.add(new GeometryFold.Edit(statementx.start(), semicolon, type + " " + namexx + ";"));
               } else {
                  edits.add(new GeometryFold.Edit(semicolon - 1, semicolon - 1, input));
                  edits.add(new GeometryFold.Edit(semicolon, semicolon, "; " + type + " " + namexx + ";"));
                  copies.append(namexx).append(" = ").append(input).append("; ");
               }
            }
         }

         for (GeometryFold.Rate rate : stage.rates.values()) {
            for (Entry<String, String> copy : stage.copies.entrySet()) {
               if (copy.getValue().equals(rate.of()) || copy.getValue().equals(rate.over())) {
                  for (int index = declared.get(copy.getKey()).start(); QUALIFIERS.contains(code.text(index)); index++) {
                     String qualifier = code.text(index);
                     if (qualifier.equals("flat") || qualifier.equals("noperspective") || qualifier.equals("centroid")) {
                        throw new GeometryFold.Refused("measures " + copy.getValue() + " across the triangle, which the fragment stage reads " + qualifier);
                     }
                  }
               }
            }
         }

         StringBuilder head = new StringBuilder("\n");

         for (Entry<String, GeometryFold.Varying> input : stage.inputs.entrySet()) {
            if (!stage.copies.containsValue(input.getKey())) {
               String typex = input.getValue().type();
               List<String> qualifiers = input.getValue().qualifiers();
               if (!qualifiers.contains("flat")
                  && (typex.startsWith("int") || typex.startsWith("uint") || typex.startsWith("ivec") || typex.startsWith("uvec"))) {
                  head.append("flat ");
               }

               qualifiers.forEach(qualifier -> head.append(qualifier).append(' '));
               head.append("in ").append(typex).append(' ').append(input.getKey()).append(";\n");
            }
         }

         Map<String, GeometryFold.Rate> signatures = new LinkedHashMap<>();

         for (GeometryFold.Rate rate : stage.rates.values()) {
            signatures.putIfAbsent(rate.type() + " " + rate.overType(), rate);
         }

         for (GeometryFold.Rate rate : signatures.values()) {
            String of = rate.type();
            String over = rate.overType();
            head.append(of)
               .append(' ')
               .append("ofEdgeRate")
               .append('(')
               .append(of)
               .append(" ofAx, ")
               .append(of)
               .append(" ofAy, ")
               .append(over)
               .append(" ofBx, ")
               .append(over)
               .append(
                  " ofBy) { float ofXx = dot(ofBx, ofBx); float ofXy = dot(ofBx, ofBy); float ofYy = dot(ofBy, ofBy); return sqrt(max((ofYy * ofAx * ofAx - 2.0 * ofXy * ofAx * ofAy + ofXx * ofAy * ofAy) / max(ofXx * ofYy - ofXy * ofXy, 1e-30), "
               )
               .append(of)
               .append("(0.0))); }\n");
         }

         edits.add(new GeometryFold.Edit(main, main, head + "void"));
         edits.add(new GeometryFold.Edit(main + 4, main + 4, "{ { " + copies + String.join(" ", stage.prologue) + " }"));
         edits.sort(Comparator.comparingInt(GeometryFold.Edit::from));
         StringBuilder text = new StringBuilder();
         int next = 0;
         int last = -1;

         for (GeometryFold.Edit edit : edits) {
            if (edit.from() <= last) {
               throw new GeometryFold.Refused("meets a fragment stage it cannot rewrite in one reading");
            }

            int from = code.at.get(edit.from());

            for (int indexx = next; indexx < from; indexx++) {
               text.append(code.all.get(indexx).text());
            }

            text.append(edit.text());
            next = code.at.get(edit.to()) + 1;
            last = edit.to();
         }

         for (int indexx = next; indexx < code.all.size(); indexx++) {
            text.append(code.all.get(indexx).text());
         }

         return text.toString();
      }
   }

   private static final class Code {
      private final List<GlslLexer.Token> all;
      private final List<Integer> at = new ArrayList<>();

      private Code(String source) {
         this.all = GlslLexer.lex(source);

         for (int index = 0; index < this.all.size(); index++) {
            GlslLexer.Token token = this.all.get(index);
            if (token.directive() == null && !token.trivia() && token.kind() != GlslLexer.Kind.NEWLINE) {
               this.at.add(index);
            }
         }
      }

      private int size() {
         return this.at.size();
      }

      private String text(int index) {
         return index >= 0 && index < this.at.size() ? this.all.get(this.at.get(index)).text() : "";
      }

      private boolean is(int index, String text) {
         return this.text(index).equals(text);
      }

      private boolean identifier(int index) {
         return index >= 0 && index < this.at.size() && this.all.get(this.at.get(index)).kind() == GlslLexer.Kind.IDENTIFIER;
      }

      private int closing(int open) {
         String opening = this.text(open);

         String close = switch (opening) {
            case "(" -> ")";
            case "[" -> "]";
            case "{" -> "}";
            default -> "";
         };
         int depth = 0;

         for (int index = open; index < this.at.size(); index++) {
            if (this.is(index, opening)) {
               depth++;
            } else if (this.is(index, close)) {
               if (--depth == 0) {
                  return index;
               }
            }
         }

         return -1;
      }

      private String join(int from, int to) {
         StringBuilder text = new StringBuilder();

         for (int index = from; index < to; index++) {
            if (index > from) {
               text.append(' ');
            }

            text.append(this.text(index));
         }

         return text.toString();
      }

      private String source(int from, int to) {
         StringBuilder text = new StringBuilder();

         for (int index = this.at.get(from); index < this.at.get(to); index++) {
            text.append(this.all.get(index).text());
         }

         return text.toString();
      }

      private Map<String, String> uniforms() throws GeometryFold.Refused {
         Map<String, String> uniforms = new HashMap<>();

         for (GeometryFold.Statement statement : this.fileScope()) {
            int uniform = statement.start();

            while (uniform < statement.end() && !this.is(uniform, "uniform") && !this.is(uniform, "{")) {
               uniform++;
            }

            if (statement.body() < 0 && this.is(uniform, "uniform")) {
               if (this.identifier(uniform + 1) && this.is(uniform + 2, "{")) {
                  int close = this.closing(uniform + 2);
                  if (close + 1 == statement.end()) {
                     for (int member = uniform + 3; member < close; member++) {
                        if (this.identifier(member) && this.identifier(member + 1) && this.is(member + 2, ";")) {
                           uniforms.put(this.text(member + 1), this.text(member));
                        }

                        while (member < close && !this.is(member, ";")) {
                           member++;
                        }
                     }
                  }
               } else if (this.identifier(uniform + 1) && this.identifier(uniform + 2) && uniform + 3 == statement.end()) {
                  uniforms.put(this.text(uniform + 2), this.text(uniform + 1));
               }
            }
         }

         return uniforms;
      }

      private List<GeometryFold.Statement> fileScope() throws GeometryFold.Refused {
         List<GeometryFold.Statement> statements = new ArrayList<>();
         int start = 0;
         int index = 0;

         while (index < this.size()) {
            String text = this.text(index);
            if (!text.equals("(") && !text.equals("[") && !text.equals("{")) {
               if (text.equals(";")) {
                  if (index > start) {
                     statements.add(new GeometryFold.Statement(start, index, -1));
                  }

                  start = index + 1;
               }

               index++;
            } else {
               int close = this.closing(index);
               if (close < 0) {
                  throw new GeometryFold.Refused("leaves a bracket open");
               }

               if (text.equals("{") && index > start && this.is(index - 1, ")")) {
                  statements.add(new GeometryFold.Statement(start, close, index));
                  start = close + 1;
               }

               index = close + 1;
            }
         }

         return statements;
      }
   }

   private record Edge(String of, String over, int first, int second) {
   }

   private record Edit(int from, int to, String text) {
   }

   private record Rate(String type, String of, String over, String overType) {
   }

   private static final class Refused extends Exception {
      private Refused(String clause) {
         super(clause, null, false, false);
      }
   }

   public record Result(String fragment, String refusal) {
      public static GeometryFold.Result refused(String refusal) {
         return new GeometryFold.Result(null, refusal);
      }

      public boolean folded() {
         return this.fragment != null;
      }
   }

   private static final class Stage {
      private final GeometryFold.Code code;
      private final Map<String, GeometryFold.Varying> inputs = new LinkedHashMap<>();
      private final Map<String, GeometryFold.Varying> outputs = new LinkedHashMap<>();
      private final Map<String, String> copies = new LinkedHashMap<>();
      private final Set<String> wide = new LinkedHashSet<>();
      private final Map<String, GeometryFold.Rate> rates = new LinkedHashMap<>();
      private String counter;
      private String positionLocal;
      private final List<String> prologue = new ArrayList<>();
      private final Map<String, String> uniforms;
      private final Map<String, String> reads = new LinkedHashMap<>();
      private final Set<String> declared = new HashSet<>();

      private Stage(GeometryFold.Code code) throws GeometryFold.Refused {
         this.code = code;
         this.uniforms = code.uniforms();
         boolean triangles = false;
         int vertices = -1;
         int body = -1;
         int end = -1;

         for (GeometryFold.Statement statement : code.fileScope()) {
            int start = statement.start();
            if (!code.is(start + 1, "main")) {
               this.declare(statement);
            }

            if (statement.body() >= 0) {
               if (code.is(start + 1, "main")) {
                  if (body >= 0 || !code.is(start, "void") || !code.is(start + 2, "(") || !code.is(start + 3, ")") || statement.body() != start + 4) {
                     throw new GeometryFold.Refused("declares its main in a shape the fold does not read");
                  }

                  body = statement.body() + 1;
                  end = statement.end();
               }
            } else if (code.is(start, "layout")) {
               int close = code.closing(start + 1);
               if (code.is(start + 1, "(") && close >= 0 && close < statement.end()) {
                  String storage = code.join(close + 1, statement.end());
                  if (storage.equals("in")) {
                     if (!code.join(start + 2, close).equals("triangles")) {
                        throw new GeometryFold.Refused("takes something other than triangles in");
                     }

                     triangles = true;
                     continue;
                  }

                  if (storage.equals("out")) {
                     vertices = strip(code.join(start + 2, close));
                     continue;
                  }

                  if (!storage.startsWith("in ") && !storage.startsWith("out ") && !storage.contains(" in ") && !storage.contains(" out ")) {
                     continue;
                  }

                  throw new GeometryFold.Refused("places a varying by layout");
               }

               throw new GeometryFold.Refused("writes a layout the fold does not read");
            } else {
               this.varying(statement);
            }
         }

         if (!triangles) {
            throw new GeometryFold.Refused("takes something other than triangles in");
         } else if (vertices != 3) {
            throw new GeometryFold.Refused("emits a strip of other than the three corners it takes in");
         } else if (body < 0) {
            throw new GeometryFold.Refused("has no main the fold can find");
         } else {
            this.main(body, end);
         }
      }

      private static int strip(String layout) {
         boolean strip = false;
         int vertices = -1;

         for (String argument : layout.split(",", -1)) {
            String written = argument.trim();
            if (written.equals("triangle_strip")) {
               strip = true;
            } else {
               if (!written.matches("max_vertices = [0-9]{1,9}")) {
                  return -1;
               }

               vertices = Integer.parseInt(written.substring(written.lastIndexOf(32) + 1));
            }
         }

         return strip ? vertices : -1;
      }

      private void declare(GeometryFold.Statement statement) {
         int start = statement.start();
         if (this.code.is(start, "struct")) {
            this.declared.add(this.code.text(start + 1));
         } else {
            for (int index = start; index < statement.end(); index++) {
               if (this.code.is(index, "=") || this.code.is(index, "{")) {
                  return;
               }

               if (this.code.is(index, "(")) {
                  if (this.code.identifier(index - 1)) {
                     this.declared.add(this.code.text(index - 1));
                  }

                  return;
               }
            }
         }
      }

      private static boolean plain(GeometryFold.Varying varying) {
         List<String> qualifiers = varying.qualifiers();
         return !qualifiers.contains("flat") && !qualifiers.contains("noperspective") && !qualifiers.contains("centroid");
      }

      private void varying(GeometryFold.Statement statement) throws GeometryFold.Refused {
         int start = statement.start();
         int end = statement.end();
         int storage = -1;

         for (int index = start; index < end; index++) {
            if (this.code.is(index, "(")) {
               return;
            }

            if (storage < 0 && (this.code.is(index, "in") || this.code.is(index, "out"))) {
               storage = index;
            }
         }

         if (storage >= 0) {
            List<String> qualifiers = new ArrayList<>();

            for (int index = start; index < storage; index++) {
               if (!GeometryFold.QUALIFIERS.contains(this.code.text(index))) {
                  throw new GeometryFold.Refused("declares a varying in a shape the fold does not read");
               }

               qualifiers.add(this.code.text(index));
            }

            int name = storage + 2;
            if (this.code.identifier(storage + 1) && this.code.identifier(name)) {
               boolean input = this.code.is(storage, "in");
               boolean unsized = this.code.is(name + 2, "]") && name + 3 == end;
               boolean sized = this.code.is(name + 2, "3") && this.code.is(name + 3, "]") && name + 4 == end;
               boolean shaped = input ? this.code.is(name + 1, "[") && (unsized || sized) : name + 1 == end;
               if (!shaped) {
                  throw new GeometryFold.Refused("declares a varying in a shape the fold does not read");
               } else {
                  GeometryFold.Varying varying = new GeometryFold.Varying(this.code.text(storage + 1), List.copyOf(qualifiers));
                  if ((input ? this.inputs : this.outputs).put(this.code.text(name), varying) != null) {
                     throw new GeometryFold.Refused("declares " + this.code.text(name) + " twice");
                  }
               }
            } else {
               throw new GeometryFold.Refused("declares a varying in a shape the fold does not read");
            }
         }
      }

      private void main(int body, int end) throws GeometryFold.Refused {
         int index = body;

         while (!this.code.is(index, "for")) {
            if (index >= end) {
               throw new GeometryFold.Refused("never loops over its three corners");
            }

            int semicolon = this.statementEnd(index, end);
            this.before(index, semicolon);
            index = semicolon + 1;
         }

         index = this.loop(index, end);
         if (this.code.is(index, "EndPrimitive")
            && this.code.is(index + 1, "(")
            && this.code.is(index + 2, ")")
            && this.code.is(index + 3, ";")
            && index + 4 == end) {
            for (String output : this.outputs.keySet()) {
               if (!this.copies.containsKey(output) && !this.wide.contains(output)) {
                  throw new GeometryFold.Refused("never writes " + output);
               }
            }
         } else {
            throw new GeometryFold.Refused("does more after its loop than end the primitive");
         }
      }

      private int statementEnd(int from, int end) throws GeometryFold.Refused {
         for (int index = from; index < end; index++) {
            if (!this.code.is(index, "(") && !this.code.is(index, "[")) {
               if (this.code.is(index, ";")) {
                  return index;
               }

               if (this.code.is(index, "{")) {
                  break;
               }
            } else {
               index = this.code.closing(index);
               if (index < 0) {
                  break;
               }
            }
         }

         throw new GeometryFold.Refused("does more before its loop than work out a value for the whole triangle");
      }

      private void before(int from, int semicolon) throws GeometryFold.Refused {
         if (this.counter == null && this.code.is(from, "int") && this.code.identifier(from + 1) && from + 2 == semicolon) {
            this.counter = this.code.text(from + 1);
         } else if (this.code.identifier(from) && this.code.identifier(from + 1) && this.code.is(from + 2, "=")) {
            String type = this.code.text(from);
            String name = this.code.text(from + 1);
            GeometryFold.Rate rate = this.rate(from + 3, semicolon);
            if (rate != null && rate.type().equals(type) && !this.inputs.containsKey(name) && !this.outputs.containsKey(name) && !this.rates.containsKey(name)) {
               this.rates.put(name, rate);
               this.prologue
                  .add(
                     type
                        + " "
                        + name
                        + " = ofEdgeRate(dFdx("
                        + rate.of()
                        + "), dFdy("
                        + rate.of()
                        + "), dFdx("
                        + rate.over()
                        + "), dFdy("
                        + rate.over()
                        + "));"
                  );
            } else {
               throw new GeometryFold.Refused("works a value out of the whole triangle that a pixel cannot");
            }
         } else {
            String target = this.code.text(from);
            if (this.outputs.containsKey(target) && this.code.is(from + 1, "=") && !this.code.is(from + 2, "=")) {
               for (int index = from + 2; index < semicolon; index++) {
                  if (this.code.identifier(index) && !this.code.is(index - 1, ".")) {
                     String name = this.code.text(index);
                     if (this.code.is(index + 1, "(")) {
                        if (this.declared.contains(name)) {
                           throw new GeometryFold.Refused("calls " + name + ", a function of its own, before its loop");
                        }
                     } else if (!name.equals("true") && !name.equals("false") && !this.rates.containsKey(name) && !this.wide.contains(name)) {
                        String type = this.uniforms.get(name);
                        if (type == null || type.contains("sampler") || type.contains("image")) {
                           throw new GeometryFold.Refused("works a value out of the whole triangle that a pixel cannot");
                        }

                        this.reads.put(name, type);
                     }
                  }
               }

               this.wide.add(target);
               this.prologue.add(this.code.source(from, semicolon) + ";");
            } else {
               throw new GeometryFold.Refused("does more before its loop than work out a value for the whole triangle");
            }
         }
      }

      private GeometryFold.Rate rate(int from, int to) {
         if (to - from == GeometryFold.RATE_TOKENS
            && this.code.is(from, "max")
            && this.code.is(from + 1, "(")
            && this.code.is(from + 2, "max")
            && this.code.is(from + 3, "(")) {
            int second = from + 4 + GeometryFold.EDGE.length + 1;
            int third = second + GeometryFold.EDGE.length + 2;
            if (this.code.is(second - 1, ",") && this.code.is(third - 2, ")") && this.code.is(third - 1, ",") && this.code.is(to - 1, ")")) {
               GeometryFold.Edge[] edges = new GeometryFold.Edge[]{this.edge(from + 4), this.edge(second), this.edge(third)};
               int spanned = 0;

               for (GeometryFold.Edge edge : edges) {
                  if (edge == null || !edge.of().equals(edges[0].of()) || !edge.over().equals(edges[0].over())) {
                     return null;
                  }

                  int pair = Math.min(edge.first(), edge.second()) * 3 + Math.max(edge.first(), edge.second());
                  spanned |= 1 << pair;
               }

               GeometryFold.Varying of = this.inputs.get(edges[0].of());
               GeometryFold.Varying over = this.inputs.get(edges[0].over());
               int triangle = 38;
               return spanned == triangle
                     && of != null
                     && over != null
                     && plain(of)
                     && plain(over)
                     && !edges[0].of().equals(edges[0].over())
                     && GeometryFold.RATE_OF.contains(of.type())
                     && GeometryFold.RATE_OVER.contains(over.type())
                  ? new GeometryFold.Rate(of.type(), edges[0].of(), edges[0].over(), over.type())
                  : null;
            } else {
               return null;
            }
         } else {
            return null;
         }
      }

      private GeometryFold.Edge edge(int at) {
         for (int index = 0; index < GeometryFold.EDGE.length; index++) {
            if (GeometryFold.EDGE[index] != null && !this.code.is(at + index, GeometryFold.EDGE[index])) {
               return null;
            }
         }

         String of = this.code.text(at + 2);
         String over = this.code.text(at + 15);
         String first = this.code.text(at + 4);
         String second = this.code.text(at + 9);
         if (of.equals(this.code.text(at + 7))
            && over.equals(this.code.text(at + 20))
            && first.equals(this.code.text(at + 17))
            && second.equals(this.code.text(at + 22))) {
            int a = corner(first);
            int b = corner(second);
            return a >= 0 && b >= 0 && a != b ? new GeometryFold.Edge(of, over, a, b) : null;
         } else {
            return null;
         }
      }

      private static int corner(String written) {
         return switch (written) {
            case "0" -> 0;
            case "1" -> 1;
            case "2" -> 2;
            default -> -1;
         };
      }

      private int loop(int at, int end) throws GeometryFold.Refused {
         boolean declaredHere = this.code.is(at + 2, "int");
         int first = declaredHere ? at + 3 : at + 2;
         String counter = this.code.text(first);
         int step = first + 8;
         boolean head = this.code.is(at + 1, "(")
            && (declaredHere || counter.equals(this.counter))
            && this.code.identifier(first)
            && this.code.is(first + 1, "=")
            && this.code.is(first + 2, "0")
            && this.code.is(first + 3, ";")
            && this.code.is(first + 4, counter)
            && this.code.is(first + 5, "<")
            && this.code.is(first + 6, "3")
            && this.code.is(first + 7, ";");
         boolean increments = this.code.join(step, step + 3).equals(counter + " + +") || this.code.join(step, step + 3).equals("+ + " + counter);
         int close = this.code.closing(step + 4);
         if (head && increments && this.code.is(step + 3, ")") && this.code.is(step + 4, "{") && close >= 0 && close < end) {
            boolean position = false;
            int index = step + 5;

            while (index < close) {
               if (this.code.is(index, "EmitVertex")
                  && this.code.is(index + 1, "(")
                  && this.code.is(index + 2, ")")
                  && this.code.is(index + 3, ";")
                  && index + 4 == close
                  && position) {
                  return close + 1;
               }

               if (!position && this.code.join(index, index + 9).equals("gl_Position = gl_in [ " + counter + " ] . gl_Position ;")) {
                  position = true;
                  index += 9;
               } else if (!position
                  && this.positionLocal == null
                  && this.code.is(index, "vec4")
                  && this.code.identifier(index + 1)
                  && this.code.join(index + 2, index + 10).equals("= gl_in [ " + counter + " ] . gl_Position ;")) {
                  this.positionLocal = this.code.text(index + 1);
                  index += 10;
               } else if (!position && this.positionLocal != null && this.code.join(index, index + 4).equals("gl_Position = " + this.positionLocal + " ;")) {
                  position = true;
                  index += 4;
               } else {
                  String output = this.code.text(index);
                  String input = this.code.text(index + 2);
                  if (this.outputs.containsKey(output)
                     && this.inputs.containsKey(input)
                     && this.code.join(index + 1, index + 7).equals("= " + input + " [ " + counter + " ] ;")) {
                     if (!this.copies.containsKey(output) && !this.wide.contains(output) && !this.copies.containsValue(input)) {
                        if (!this.outputs.get(output).type().equals(this.inputs.get(input).type())) {
                           throw new GeometryFold.Refused("copies " + input + " into a varying of another type");
                        }

                        this.copies.put(output, input);
                        index += 7;
                        continue;
                     }

                     throw new GeometryFold.Refused("writes " + output + " or reads " + input + " more than once");
                  }
                  break;
               }
            }

            throw new GeometryFold.Refused("does something other than copy each corner in its loop");
         } else {
            throw new GeometryFold.Refused("loops over something other than its three corners");
         }
      }
   }

   private record Statement(int start, int end, int body) {
   }

   private record Varying(String type, List<String> qualifiers) {
   }
}
