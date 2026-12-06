package dev.velorium.glsl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class EntityVertex {
   public static final String IDENTIFIERS = "EntityIds";
   public static final String MID_TEX_COORD = "MidTexCoord";
   public static final String TANGENT = "Tangent";
   public static final List<String> APPENDED = List.of("EntityIds", "MidTexCoord", "Tangent");
   public static final List<String> ATTRIBUTES = Stream.concat(Stream.of("Position", "Color", "UV0", "UV1", "UV2", "Normal"), APPENDED.stream()).toList();
   public static final Set<String> ANSWERED = Set.of("mc_midTexCoord", "at_tangent");
   public static final String FULL_LIGHT = "vec4(240.0, 240.0, 0.0, 1.0)";

   private EntityVertex() {
   }

   public static List<String> prologue(Set<String> used, Map<String, String> synthesized, boolean fullbright) {
      List<String> lines = new ArrayList<>();

      for (String attribute : ATTRIBUTES) {
         lines.add("in " + VertexPrologue.elementType(attribute) + " " + attribute + ";");
      }

      String light = fullbright ? "vec4(240.0, 240.0, 0.0, 1.0)" : "vec4(UV2, 0.0, 1.0)";
      lines.add("#define of_Vertex vec4(Position, 1.0)");
      lines.add("#define of_Color Color");
      lines.add("#define of_MultiTexCoord0 vec4(UV0, 0.0, 1.0)");
      lines.add("#define of_MultiTexCoord1 " + light);
      lines.add("#define of_MultiTexCoord2 " + light);
      lines.addAll(VertexPrologue.blankTexCoords());
      lines.add("#define of_Normal Normal.xyz");
      VertexPrologue.globals(used, synthesized, Map.of())
         .forEach((name, type) -> lines.add(ANSWERED.contains(name) ? "#define " + name + " " + answer(name, type) : VertexPrologue.declaration(name, type)));
      return List.copyOf(lines);
   }

   private static String answer(String name, String type) {
      return name.equals("at_tangent") ? tangent(type) : midTexCoord(type);
   }

   static String midTexCoord(String type) {
      return switch (type) {
         case "float" -> "MidTexCoord.x";
         case "vec2" -> "MidTexCoord";
         case "vec3" -> "vec3(MidTexCoord, 0.0)";
         case "vec4" -> "vec4(MidTexCoord, 0.0, 1.0)";
         default -> VertexPrologue.zero(type);
      };
   }

   static String tangent(String type) {
      return switch (type) {
         case "float" -> "Tangent.x";
         case "vec2" -> "Tangent.xy";
         case "vec3" -> "Tangent.xyz";
         case "vec4" -> "Tangent";
         default -> VertexPrologue.zero(type);
      };
   }
}
