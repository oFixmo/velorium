package dev.velorium.glsl;

import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.source.IncludeExpander;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class VaryingSplit {
   private static final String MATRIX_COLUMN = "of_vmat_";
   private static final String STRUCT_MEMBER = "of_vstruct_";
   private static final String ARRAY_ELEMENT = "of_varr_";
   private static final Pattern ARRAY_SUFFIX = Pattern.compile("\\[\\s*([1-9]\\d{0,2})\\s*\\]$");
   private static final Set<String> STRUCT_MEMBER_TYPES = Set.of(
      "float", "vec2", "vec3", "vec4", "int", "ivec2", "ivec3", "ivec4", "uint", "uvec2", "uvec3", "uvec4", "double", "dvec2", "dvec3", "dvec4"
   );
   private final TokenStream tokens;
   private final IncludeExpander.ExpandedUnit unit;
   private final ProgramStage stage;
   private final VaryingSplit.Declarations declarations;
   private final Map<String, String> macroAliases;
   private final List<VaryingSplit.SplitMatrix> matrices = new ArrayList<>();
   private final List<VaryingSplit.SplitStruct> structs = new ArrayList<>();
   private final List<VaryingSplit.SplitArray> arrays = new ArrayList<>();

   VaryingSplit(
      TokenStream tokens, IncludeExpander.ExpandedUnit unit, ProgramStage stage, VaryingSplit.Declarations declarations, Map<String, String> macroAliases
   ) {
      this.tokens = tokens;
      this.unit = unit;
      this.stage = stage;
      this.declarations = declarations;
      this.macroAliases = macroAliases;
   }

   void split() {
      this.splitMatrixVaryings();
      this.splitStructVaryings();
      this.splitArrayVaryings();
   }

   boolean any() {
      return !this.matrices.isEmpty() || !this.structs.isEmpty() || !this.arrays.isEmpty();
   }

   List<VaryingSplit.SplitMatrix> matrices() {
      return this.matrices;
   }

   List<VaryingSplit.SplitStruct> structs() {
      return this.structs;
   }

   List<VaryingSplit.SplitArray> arrays() {
      return this.arrays;
   }

   List<String> interfaceNames(boolean input) {
      List<String> names = new ArrayList<>();

      for (VaryingSplit.SplitMatrix split : this.matrices) {
         if (split.input() == input) {
            for (int column = 0; column < split.columns(); column++) {
               names.add(matrixColumnName(split.name(), column));
            }
         }
      }

      for (VaryingSplit.SplitStruct splitx : this.structs) {
         if (splitx.input() == input) {
            splitx.members().forEach(member -> names.add(structMemberName(splitx.name(), member.name())));
         }
      }

      for (VaryingSplit.SplitArray splitxx : this.arrays) {
         if (splitxx.input() == input) {
            for (int element = 0; element < splitxx.size(); element++) {
               names.add(arrayElementName(splitxx.name(), element));
            }
         }
      }

      return List.copyOf(names);
   }

   List<String> interfaceNamesOf(String name) {
      List<String> names = new ArrayList<>();

      for (VaryingSplit.SplitMatrix split : this.matrices) {
         if (split.name().equals(name)) {
            for (int column = 0; column < split.columns(); column++) {
               names.add(matrixColumnName(name, column));
            }
         }
      }

      for (VaryingSplit.SplitStruct splitx : this.structs) {
         if (splitx.name().equals(name)) {
            splitx.members().forEach(member -> names.add(structMemberName(name, member.name())));
         }
      }

      for (VaryingSplit.SplitArray splitxx : this.arrays) {
         if (splitxx.name().equals(name)) {
            for (int element = 0; element < splitxx.size(); element++) {
               names.add(arrayElementName(name, element));
            }
         }
      }

      return List.copyOf(names);
   }

   List<String> splitInputs() {
      List<String> names = new ArrayList<>();
      this.matrices.forEach(split -> {
         if (split.input()) {
            names.add(split.name());
         }
      });
      this.structs.forEach(split -> {
         if (split.input()) {
            names.add(split.name());
         }
      });
      this.arrays.forEach(split -> {
         if (split.input()) {
            names.add(split.name());
         }
      });
      return List.copyOf(names);
   }

   boolean forgetInput(String name) {
      boolean any = this.matrices.removeIf(split -> split.input() && split.name().equals(name));
      any |= this.structs.removeIf(split -> split.input() && split.name().equals(name));
      return any | this.arrays.removeIf(split -> split.input() && split.name().equals(name));
   }

   private void splitMatrixVaryings() {
      if (this.stage != ProgramStage.COMPUTE) {
         int[] lines = this.tokens.lineNumbers();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.directive() == null && this.unit.isLive(lines[index])) {
               String storage = GlslTranslator.storageWord(token, this.macroAliases);
               if (storage != null) {
                  boolean input = storage.equals("in");
                  if (!input || this.stage != ProgramStage.VERTEX) {
                     GlslTranslator.FileScope declared = this.declarations.read(index, LegacyGlsl.TYPE_NAMES);
                     if (declared != null) {
                        VaryingSplit.MatrixColumns layout = matrixColumns(declared.type());
                        if (layout != null) {
                           boolean anyArray = declared.names().stream().anyMatch(namex -> declared.declarators().getOrDefault(namex, "").contains("["));
                           if (!anyArray) {
                              this.tokens.blankRange(declared.start(), declared.end());

                              for (String name : declared.names()) {
                                 this.matrices
                                    .add(
                                       new VaryingSplit.SplitMatrix(name, declared.type(), layout.columnType(), layout.columns(), declared.qualifier(), input)
                                    );
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static VaryingSplit.MatrixColumns matrixColumns(String type) {
      String prefix = "";
      String rest = type;
      if (type.startsWith("dmat")) {
         prefix = "d";
         rest = type.substring(1);
      }

      if (!rest.startsWith("mat")) {
         return null;
      } else {
         rest = rest.substring(3);
         int by = rest.indexOf(120);

         int columns;
         int rows;
         try {
            if (by < 0) {
               columns = Integer.parseInt(rest);
               rows = columns;
            } else {
               columns = Integer.parseInt(rest.substring(0, by));
               rows = Integer.parseInt(rest.substring(by + 1));
            }
         } catch (NumberFormatException var7) {
            return null;
         }

         return columns >= 2 && columns <= 4 && rows >= 2 && rows <= 4 ? new VaryingSplit.MatrixColumns(prefix + "vec" + rows, columns) : null;
      }
   }

   static String matrixColumnName(String matrix, int column) {
      return "of_vmat_" + matrix + "_" + column;
   }

   private void splitStructVaryings() {
      if (this.stage != ProgramStage.COMPUTE) {
         Map<String, List<VaryingSplit.StructMember>> definitions = this.structDefinitions();
         if (!definitions.isEmpty()) {
            int[] lines = this.tokens.lineNumbers();

            for (int index = 0; index < this.tokens.size(); index++) {
               GlslLexer.Token token = this.tokens.get(index);
               if (token.directive() == null && this.unit.isLive(lines[index])) {
                  String storage = GlslTranslator.storageWord(token, this.macroAliases);
                  if (storage != null) {
                     boolean input = storage.equals("in");
                     if (!input || this.stage != ProgramStage.VERTEX) {
                        GlslTranslator.FileScope declared = this.declarations.read(index, definitions.keySet());
                        if (declared != null) {
                           List<VaryingSplit.StructMember> members = definitions.get(declared.type());
                           boolean anyArray = declared.names().stream().anyMatch(namex -> declared.declarators().getOrDefault(namex, "").contains("["));
                           if (!anyArray) {
                              this.tokens.blankRange(declared.start(), declared.end());

                              for (String name : declared.names()) {
                                 this.structs.add(new VaryingSplit.SplitStruct(name, declared.type(), members, declared.qualifier(), input));
                              }
                           }
                        }
                     }
                  }
               }
            }

            Set<String> moved = new HashSet<>();

            for (VaryingSplit.SplitStruct split : this.structs) {
               if (moved.add(split.structType())) {
                  int[] definition = this.definitionRange(split.structType());
                  if (definition != null) {
                     this.tokens.blankRange(definition[0], definition[1]);
                  }
               }
            }
         }
      }
   }

   private Map<String, List<VaryingSplit.StructMember>> structDefinitions() {
      Map<String, List<VaryingSplit.StructMember>> definitions = new LinkedHashMap<>();
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("struct") && token.directive() == null && this.unit.isLive(lines[index])) {
            int name = this.tokens.significantAfter(index);
            int open = this.tokens.significantAfter(name);
            if (name >= 0 && open >= 0 && this.tokens.get(name).kind() == GlslLexer.Kind.IDENTIFIER && this.tokens.get(open).operator("{")) {
               int close = this.tokens.matchingBracket(open);
               int semicolon = this.tokens.significantAfter(close);
               if (close >= 0 && semicolon >= 0 && this.tokens.get(semicolon).operator(";")) {
                  List<VaryingSplit.StructMember> members = this.structMembers(open + 1, close - 1);
                  if (members != null && !members.isEmpty()) {
                     definitions.putIfAbsent(this.tokens.get(name).text(), members);
                  }
               }
            }
         }
      }

      return definitions;
   }

   private List<VaryingSplit.StructMember> structMembers(int start, int end) {
      List<VaryingSplit.StructMember> members = new ArrayList<>();
      List<Integer> statement = new ArrayList<>();

      for (int scan : this.tokens.significantRange(start, end)) {
         GlslLexer.Token token = this.tokens.get(scan);
         if (!token.operator(";")) {
            statement.add(scan);
         } else {
            if (statement.size() < 2) {
               return null;
            }

            String type = this.tokens.get(statement.get(0)).text();
            if (!STRUCT_MEMBER_TYPES.contains(type)) {
               return null;
            }

            for (int part = 1; part < statement.size(); part++) {
               GlslLexer.Token piece = this.tokens.get(statement.get(part));
               if (!piece.operator(",")) {
                  if (piece.kind() != GlslLexer.Kind.IDENTIFIER) {
                     return null;
                  }

                  members.add(new VaryingSplit.StructMember(type, piece.text()));
               }
            }

            statement.clear();
         }
      }

      return statement.isEmpty() ? members : null;
   }

   private int[] definitionRange(String structType) {
      int[] lines = this.tokens.lineNumbers();

      for (int index = 0; index < this.tokens.size(); index++) {
         GlslLexer.Token token = this.tokens.get(index);
         if (token.identifier("struct") && token.directive() == null && this.unit.isLive(lines[index])) {
            int name = this.tokens.significantAfter(index);
            int open = this.tokens.significantAfter(name);
            if (name >= 0 && open >= 0 && this.tokens.get(name).identifier(structType) && this.tokens.get(open).operator("{")) {
               int close = this.tokens.matchingBracket(open);
               int semicolon = this.tokens.significantAfter(close);
               if (close >= 0 && semicolon >= 0 && this.tokens.get(semicolon).operator(";")) {
                  return new int[]{index, semicolon};
               }
            }
         }
      }

      return null;
   }

   static String structMemberName(String struct, String member) {
      return "of_vstruct_" + struct + "_" + member;
   }

   private void splitArrayVaryings() {
      boolean output = this.stage == ProgramStage.VERTEX;
      if (output || this.stage == ProgramStage.FRAGMENT) {
         String wanted = output ? "out" : "in";
         int[] lines = this.tokens.lineNumbers();

         for (int index = 0; index < this.tokens.size(); index++) {
            GlslLexer.Token token = this.tokens.get(index);
            if (token.directive() == null && this.unit.isLive(lines[index]) && wanted.equals(GlslTranslator.storageWord(token, this.macroAliases))) {
               GlslTranslator.FileScope declared = this.declarations.read(index, LegacyGlsl.TYPE_NAMES);
               if (declared != null && STRUCT_MEMBER_TYPES.contains(declared.type())) {
                  List<VaryingSplit.SplitArray> found = new ArrayList<>();

                  for (String name : declared.names()) {
                     String prefix = declared.type() + " " + name;
                     String declarator = declared.declarators().getOrDefault(name, "");
                     Matcher size = declarator.startsWith(prefix) ? ARRAY_SUFFIX.matcher(declarator.substring(prefix.length())) : null;
                     if (size == null || !size.matches()) {
                        found.clear();
                        break;
                     }

                     found.add(new VaryingSplit.SplitArray(name, declared.type(), Integer.parseInt(size.group(1)), declared.qualifier(), !output));
                  }

                  if (!found.isEmpty()) {
                     this.tokens.blankRange(declared.start(), declared.end());
                     this.arrays.addAll(found);
                  }
               }
            }
         }
      }
   }

   static String arrayElementName(String array, int element) {
      return "of_varr_" + array + "_" + element;
   }

   String matrixPrologue() {
      StringBuilder assignments = new StringBuilder();

      for (VaryingSplit.SplitMatrix split : this.matrices) {
         if (split.input()) {
            assignments.append(split.name()).append(" = ").append(split.matrixType()).append('(');

            for (int column = 0; column < split.columns(); column++) {
               if (column > 0) {
                  assignments.append(", ");
               }

               assignments.append(matrixColumnName(split.name(), column));
            }

            assignments.append("); ");
         }
      }

      return assignments.toString();
   }

   String matrixEpilogue() {
      StringBuilder assignments = new StringBuilder();

      for (VaryingSplit.SplitMatrix split : this.matrices) {
         if (!split.input()) {
            for (int column = 0; column < split.columns(); column++) {
               assignments.append(matrixColumnName(split.name(), column)).append(" = ").append(split.name()).append('[').append(column).append("]; ");
            }
         }
      }

      return assignments.toString();
   }

   String structPrologue() {
      StringBuilder assignments = new StringBuilder();

      for (VaryingSplit.SplitStruct split : this.structs) {
         if (split.input()) {
            assignments.append(split.name()).append(" = ").append(split.structType()).append('(');

            for (int member = 0; member < split.members().size(); member++) {
               if (member > 0) {
                  assignments.append(", ");
               }

               assignments.append(structMemberName(split.name(), split.members().get(member).name()));
            }

            assignments.append("); ");
         }
      }

      return assignments.toString();
   }

   String structEpilogue() {
      StringBuilder assignments = new StringBuilder();

      for (VaryingSplit.SplitStruct split : this.structs) {
         if (!split.input()) {
            for (VaryingSplit.StructMember member : split.members()) {
               assignments.append(structMemberName(split.name(), member.name()))
                  .append(" = ")
                  .append(split.name())
                  .append('.')
                  .append(member.name())
                  .append("; ");
            }
         }
      }

      return assignments.toString();
   }

   String arrayPrologue() {
      StringBuilder assignments = new StringBuilder();

      for (VaryingSplit.SplitArray split : this.arrays) {
         if (split.input()) {
            for (int element = 0; element < split.size(); element++) {
               assignments.append(split.name()).append('[').append(element).append("] = ").append(arrayElementName(split.name(), element)).append("; ");
            }
         }
      }

      return assignments.toString();
   }

   String arrayEpilogue() {
      StringBuilder assignments = new StringBuilder();

      for (VaryingSplit.SplitArray split : this.arrays) {
         if (!split.input()) {
            for (int element = 0; element < split.size(); element++) {
               assignments.append(arrayElementName(split.name(), element)).append(" = ").append(split.name()).append('[').append(element).append("]; ");
            }
         }
      }

      return assignments.toString();
   }

   @FunctionalInterface
   interface Declarations {
      GlslTranslator.FileScope read(int var1, Set<String> var2);
   }

   record MatrixColumns(String columnType, int columns) {
   }

   record SplitArray(String name, String type, int size, String qualifier, boolean input) {
   }

   record SplitMatrix(String name, String matrixType, String columnType, int columns, String qualifier, boolean input) {
   }

   record SplitStruct(String name, String structType, List<VaryingSplit.StructMember> members, String qualifier, boolean input) {
   }

   record StructMember(String type, String name) {
   }
}
