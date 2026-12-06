package dev.velorium.glsl;

import dev.velorium.pack.model.AlphaTest;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.texture.CustomImages;
import dev.velorium.pack.texture.VolumeAtlas;
import dev.velorium.uniform.ClipSpace;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;

record Emitter(
   ProgramStage stage,
   VertexInputs inputs,
   List<String> bound,
   AlphaTest alphaTest,
   Set<String> extensions,
   Map<String, String> engineDefines,
   Map<String, String> memoryQualifiers,
   Map<String, String> imageFormats,
   Set<String> used,
   Set<String> declaredNames,
   Map<String, String> synthesized,
   Map<String, VolumeAtlas> readVolumes,
   Map<Integer, GlslTranslator.Output> packOutputs,
   int maxFragmentOutput,
   Map<String, String> owedOutputs,
   VaryingSplit splits,
   int gameTextureMatrix,
   int gameModelView,
   int softRewrites,
   int trigCalls,
   int hashCalls,
   Set<String> packBuiltinCalls,
   boolean mainWrapped,
   boolean depthEpilogue,
   boolean terrainPrologue,
   boolean distantPrologue,
   boolean entityWrapped,
   boolean linesWrapped,
   boolean alphaEpilogue,
   boolean covers,
   boolean wrapsFragment,
   boolean ordered,
   boolean namesFragDepth,
   boolean makesOverlayColour,
   boolean coreProfile,
   boolean computeDerivativeLayout
) {
   private static final String VERSION = "#version 460 core";
   private static final String UNIFORM_BLOCK = "OfGlobals";
   private static final Set<String> INTEGER_MEMBER_TYPES = Set.of(
      "int", "ivec2", "ivec3", "ivec4", "uint", "uvec2", "uvec3", "uvec4", "double", "dvec2", "dvec3", "dvec4"
   );
   private static final String OVERLAY_TEXEL = "ofOverlayTexel";
   private static final String FOG_STRUCT = "struct OfFog { vec4 color; float density; float start; float end; float scale; };";
   private static final String COVERAGE = "ofCoverage";
   private static final String FAR_PLANE = ClipSpace.REVERSED.z < 0.0F ? "0.0" : "1.0";

   String header(List<TranslatedUnit.Uniform> block, List<TranslatedUnit.Uniform> samplers, Set<String> varyings, Set<String> shadowed) {
      List<String> lines = new ArrayList<>();
      lines.add("#version 460 core");
      this.extensions.forEach(extension -> lines.add("#extension " + extension + " : enable"));

      if (this.computeDerivativeLayout) {
         lines.add("layout(derivative_group_quadsKHR) in;");
      }

      for (Entry<String, String> define : this.engineDefines.entrySet()) {
         lines.add(define.getValue().isEmpty() ? "#define " + define.getKey() : "#define " + define.getKey() + " " + define.getValue());
      }

      if (block.stream().anyMatch(member -> member.name().equals("of_Fog"))) {
         lines.add("struct OfFog { vec4 color; float density; float start; float end; float scale; };");
      }

      if (!block.isEmpty()) {
         lines.add("layout(std140) uniform OfGlobals {");

         for (TranslatedUnit.Uniform member : block) {
            lines.add("\t" + member.declaration() + ";");
         }

         lines.add("};");
      }

      if (this.gameTextureMatrix > 0 || this.gameModelView > 0) {
         lines.addAll(GameTransforms.BLOCK);
      }

      for (TranslatedUnit.Uniform sampler : samplers) {
         lines.add(this.declareOpaque(sampler));
      }

      if (this.stage == ProgramStage.VERTEX) {
         switch (this.inputs) {
            case FULLSCREEN:
               lines.addAll(LegacyGlsl.FULLSCREEN_ATTRIBUTES);
               VertexPrologue.globals(this.used, this.synthesized, Map.of()).forEach((name, type) -> {
                  // The fullscreen attributes (vaPosition, vaUV0) are answered in both profiles:
                  // compatibility-profile packs declare them too (PTGI E12 is all-compatibility,
                  // IterationRP's final passes are), and leaving one unanswered makes it a
                  // zero-initialised local, which collapses every vertex of the pass to a single
                  // clip-space point so the pass rasterises nothing at all.
                  String elementx = LegacyGlsl.fullscreenElement(name, type);
                  lines.add(elementx != null ? "#define " + name + " " + elementx : VertexPrologue.declaration(name, type));
               });
               break;
            case TERRAIN:
            case TERRAIN_SEPARATE_AO:
               lines.addAll(SodiumVertex.prologue(this.bound, this.used, this.synthesized, this.inputs.separateAo()));
               break;
            case ENTITY:
            case ENTITY_FULLBRIGHT:
               lines.addAll(EntityVertex.prologue(this.used, this.synthesized, this.inputs.fullbright()));
               break;
            case GLINT:
               lines.addAll(GlintVertex.prologue(this.used, this.synthesized));
               break;
            case CRUMBLING:
               lines.addAll(CrumblingVertex.prologue(this.used, this.synthesized));
               break;
            case MOVING_BLOCK:
               lines.addAll(MovingBlockVertex.prologue(this.used, this.synthesized));
               break;
            case GLYPH:
               lines.addAll(GlyphVertex.prologue(this.bound, this.used, this.synthesized));
               break;
            case LINES:
               lines.addAll(LinesVertex.prologue(this.used, this.synthesized));
               lines.addAll(LinesVertex.widen());
               break;
            case PARTICLE:
               lines.addAll(ParticleVertex.prologue(this.used, this.synthesized));
               break;
            case SKY:
               lines.addAll(SkyVertex.prologue(this.bound, this.used, this.synthesized));
               break;
            case CLOUDS:
               lines.addAll(CloudVertex.prologue(this.used, this.synthesized));
               break;
            case DISTANT:
               lines.addAll(DistantVertex.prologue(this.bound, this.used, this.synthesized));
               break;
            case WORLD:
               for (Entry<String, String> attribute : LegacyGlsl.FIXED_ATTRIBUTES.entrySet()) {
                  if (this.used.contains(attribute.getKey())) {
                     lines.add("in " + attribute.getValue() + ";");
                  }
               }

               for (Entry<String, String> attributex : LegacyGlsl.ENGINE_ATTRIBUTES.entrySet()) {
                  if (this.used.contains(attributex.getKey()) && !this.declaredNames.contains(attributex.getKey())) {
                     lines.add("in " + attributex.getValue() + ";");
                  }
               }
         }

         lines.add("invariant gl_Position;");
      }

      if (this.softRewrites > 0) {
         lines.add(
            "float ofShadowCompare(sampler2D ofMap, vec3 ofAt, ivec2 ofOffset) { vec2 ofSize = vec2(textureSize(ofMap, 0)); vec2 ofUv = ofAt.xy + vec2(ofOffset) / ofSize; vec4 ofTests = step(vec4(ofAt.z), textureGather(ofMap, ofUv, 0)); vec2 ofPart = fract(ofUv * ofSize - 0.5); return mix(mix(ofTests.w, ofTests.z, ofPart.x), mix(ofTests.x, ofTests.y, ofPart.x), ofPart.y); }"
         );
         lines.add("float ofShadowCompare(sampler2D ofMap, vec3 ofAt) { return ofShadowCompare(ofMap, ofAt, ivec2(0)); }");
         lines.add("float ofShadowCompare(sampler2D ofMap, vec3 ofAt, float ofLod) { return ofShadowCompare(ofMap, ofAt, ivec2(0)); }");
         lines.add("float ofShadowCompare(sampler2D ofMap, vec3 ofAt, float ofLod, ivec2 ofOffset) { return ofShadowCompare(ofMap, ofAt, ofOffset); }");
         lines.add("float ofShadowCompare(sampler2D ofMap, vec3 ofAt, ivec2 ofOffset, float ofBias) { return ofShadowCompare(ofMap, ofAt, ofOffset); }");
      }

      if (this.trigCalls > 0) {
         for (String shape : new String[]{"float", "vec2", "vec3", "vec4"}) {
            lines.add(
               shape
                  + " ofReducedSin("
                  + shape
                  + " ofX) { "
                  + shape
                  + " ofK = floor(ofX * 0.15915494); "
                  + shape
                  + " ofR = ofX - ofK * 6.28125 - ofK * 1.9353072e-3; ofR -= 6.2831855 * step(3.1415927, ofR); "
                  + shape
                  + " ofS = sign(ofR); "
                  + shape
                  + " ofA = 1.5707964 - abs(abs(ofR) - 1.5707964); "
                  + shape
                  + " ofZ = ofA * ofA; return clamp(ofS * ofA * (1.0 + ofZ * (-1.6666654611e-1 + ofZ * (8.3321608736e-3 + ofZ * (-1.9515295891e-4)))), -1.0, 1.0); }"
            );
            lines.add(shape + " ofReducedCos(" + shape + " ofX) { return ofReducedSin(ofX + 1.5707964); }");
         }
      }

      if (this.hashCalls > 0) {
         lines.add(
            "float ofHash(vec2 ofP) { uvec2 ofV = floatBitsToUint(ofP); uint ofN = (ofV.x * 1597334677u) ^ (ofV.y * 3812015801u); ofN ^= ofN >> 16u; ofN *= 2246822519u; ofN ^= ofN >> 13u; ofN *= 3266489917u; ofN ^= ofN >> 16u; return float(ofN) * 2.3283064365386963e-10; }"
         );
         lines.add(
            "float ofHash(vec3 ofP) { uvec3 ofV = floatBitsToUint(ofP); uint ofN = ofV.x ^ (ofV.y * 1597334677u) ^ (ofV.z * 3812015801u); ofN ^= ofN >> 16u; ofN *= 2246822519u; ofN ^= ofN >> 13u; ofN *= 3266489917u; ofN ^= ofN >> 16u; return float(ofN) * 2.3283064365386963e-10; }"
         );
      }

      lines.addAll(PackBuiltins.definitions(this.packBuiltinCalls));
      if (this.stage == ProgramStage.GEOMETRY && this.depthEpilogue) {
         lines.add("void of_EmitVertex() { gl_Position.z = of_DepthConv.x * gl_Position.z + of_DepthConv.y * gl_Position.w; EmitVertex(); }");
      }

      this.readVolumes.forEach((name, atlas) -> lines.addAll(VolumeFlattening.helper(name, atlas)));
      if (this.stage != ProgramStage.GEOMETRY) {
         if (varyings.contains("of_FogFragCoord")) {
            lines.add((this.stage == ProgramStage.VERTEX ? "out" : "in") + " float of_FogFragCoord;");
         }

         if (this.stage == ProgramStage.VERTEX && this.used.contains("of_FrontColor")) {
            lines.add("vec4 of_FrontColor;");
         }

         if (varyings.contains("entityColor")) {
            lines.add((this.stage == ProgramStage.VERTEX ? "out" : "in") + " vec4 entityColor;");
         }

         for (String identifier : GlslTranslator.ENTITY_IDS) {
            if (varyings.contains(identifier)) {
               lines.add("flat " + (this.stage == ProgramStage.VERTEX ? "out" : "in") + " int " + identifier + ";");
            }
         }
      } else if (this.inputs.overlay()) {
         lines.add("vec4 entityColor = vec4(0.0);");

         for (String identifierx : GlslTranslator.ENTITY_IDS) {
            lines.add("int " + identifierx + " = 0;");
         }
      }

      for (VaryingSplit.SplitMatrix split : this.splits.matrices()) {
         lines.add(split.matrixType() + " " + split.name() + ";");
         String storage = split.input() ? "in" : "out";
         String qualified = split.qualifier().isEmpty() ? storage + " " + split.columnType() : split.qualifier() + " " + storage + " " + split.columnType();
         String arraySuffix = this.stage == ProgramStage.GEOMETRY && split.input() ? "[]" : "";

         for (int column = 0; column < split.columns(); column++) {
            lines.add(qualified + " " + VaryingSplit.matrixColumnName(split.name(), column) + arraySuffix + ";");
         }
      }

      Set<String> defined = new HashSet<>();

      for (VaryingSplit.SplitStruct split : this.splits.structs()) {
         if (defined.add(split.structType())) {
            StringBuilder definition = new StringBuilder("struct ").append(split.structType()).append(" { ");

            for (VaryingSplit.StructMember member : split.members()) {
               definition.append(member.type()).append(' ').append(member.name()).append("; ");
            }

            lines.add(definition.append("};").toString());
         }

         lines.add(split.structType() + " " + split.name() + ";");
         String storage = split.input() ? "in" : "out";
         String arraySuffix = this.stage == ProgramStage.GEOMETRY && split.input() ? "[]" : "";

         for (VaryingSplit.StructMember member : split.members()) {
            String qualifier = split.qualifier();
            if (INTEGER_MEMBER_TYPES.contains(member.type()) && !qualifier.contains("flat")) {
               qualifier = qualifier.isEmpty() ? "flat" : "flat " + qualifier;
            }

            String qualified = qualifier.isEmpty() ? storage + " " + member.type() : qualifier + " " + storage + " " + member.type();
            lines.add(qualified + " " + VaryingSplit.structMemberName(split.name(), member.name()) + arraySuffix + ";");
         }
      }

      for (VaryingSplit.SplitArray split : this.splits.arrays()) {
         lines.add(split.type() + " " + split.name() + "[" + split.size() + "];");
         String storage = split.input() ? "in" : "out";
         String qualifier = split.qualifier();
         if (INTEGER_MEMBER_TYPES.contains(split.type()) && !qualifier.contains("flat")) {
            qualifier = qualifier.isEmpty() ? "flat" : "flat " + qualifier;
         }

         String qualified = qualifier.isEmpty() ? storage + " " + split.type() : qualifier + " " + storage + " " + split.type();
         String arraySuffix = this.stage == ProgramStage.GEOMETRY && split.input() ? "[]" : "";

         for (int element = 0; element < split.size(); element++) {
            lines.add(qualified + " " + VaryingSplit.arrayElementName(split.name(), element) + arraySuffix + ";");
         }
      }

      for (int slot = 0; slot <= this.maxFragmentOutput; slot++) {
         GlslTranslator.Output output = this.packOutputs.get(slot);
         lines.add("layout(location = " + slot + ") out " + (output == null ? "vec4" : output.type()) + " " + this.outputName(slot, shadowed) + ";");
      }

      if (this.covers) {
         lines.add("layout(location = " + (this.maxFragmentOutput + 1) + ") out float ofCoverage;");
      }

      if (this.ordered) {
         StringBuilder order = new StringBuilder("void ofOrderOutputs() {");

         for (int slot = 0; slot <= this.maxFragmentOutput; slot++) {
            order.append(' ').append(this.outputName(slot, shadowed)).append(';');
         }

         if (this.covers) {
            order.append(' ').append("ofCoverage").append(';');
         }

         lines.add(order.append(" }").toString());
      }

      this.owedOutputs.forEach((name, qualifiedx) -> lines.add(outDeclaration(name, qualifiedx)));
      return String.join("\n", lines) + "\n";
   }

   String wrapper(Set<String> varyings, Set<String> shadowed) {
      if (!this.mainWrapped) {
         return "";
      } else {
         String body = this.linesWrapped
            ? "of_LineOffset = Normal.xyz; ofPackMain(); vec4 of_LineEnd = gl_Position; gl_Position = vec4(0.0); of_LineOffset = vec3(0.0); ofPackMain(); of_WidenLine(gl_Position, of_LineEnd);"
            : "ofPackMain();";
         return "void main() { "
            + (this.terrainPrologue ? "ofSodiumVertex(); " : "")
            + (this.distantPrologue ? "ofDistantVertex(); " : "")
            + this.overlayPrologue()
            + this.identifierPrologue(varyings)
            + (this.wrapsFragment() ? "ofOrderOutputs(); " : "")
            + this.coveragePrologue()
            + this.owedPrologue()
            + this.splits.matrixPrologue()
            + this.splits.structPrologue()
            + this.splits.arrayPrologue()
            + body
            + this.splits.matrixEpilogue()
            + this.splits.structEpilogue()
            + this.splits.arrayEpilogue()
            + (
               this.depthEpilogue && this.stage == ProgramStage.VERTEX
                  ? " gl_Position.z = of_DepthConv.x * gl_Position.z + of_DepthConv.y * gl_Position.w;"
                  : ""
            )
            + (this.alphaEpilogue ? " " + this.alphaTest.discard(this.outputName(0, shadowed) + ".a") : "")
            + (this.covers ? " ofCoverage = " + (this.inputs == VertexInputs.SKY ? FAR_PLANE : this.writtenDepth()) + ";" : "")
            + " }\n";
      }
   }

   private boolean owesInitialisers() {
      return this.mainWrapped && !this.owedOutputs.isEmpty();
   }

   private String owedPrologue() {
      if (!this.owesInitialisers()) {
         return "";
      } else {
         StringBuilder assignments = new StringBuilder();
         this.owedOutputs.forEach((name, qualified) -> assignments.append(initialiser(name, qualified)).append(' '));
         return assignments.toString();
      }
   }

   private String writtenDepth() {
      return this.namesFragDepth ? "gl_FragDepth" : "gl_FragCoord.z";
   }

   private String coveragePrologue() {
      return this.covers && this.namesFragDepth && this.inputs != VertexInputs.SKY ? "gl_FragDepth = gl_FragCoord.z; " : "";
   }

   private String overlayPrologue() {
      return !this.makesOverlayColour
         ? ""
         : "vec4 ofOverlayTexel = texelFetch(ofOverlay, UV1, 0); entityColor = vec4(ofOverlayTexel.rgb, 1.0 - ofOverlayTexel.a); entityColor.rgb *= float(entityColor.a != 0.0); ";
   }

   private String identifierPrologue(Set<String> varyings) {
      if (!this.entityWrapped) {
         return "";
      } else {
         StringBuilder written = new StringBuilder();

         for (int lane = 0; lane < GlslTranslator.ENTITY_IDS.size(); lane++) {
            String identifier = GlslTranslator.ENTITY_IDS.get(lane);
            if (varyings.contains(identifier)) {
               written.append(identifier).append(" = int(").append("EntityIds").append('[').append(lane).append("]); ");
            }
         }

         return written.toString();
      }
   }

   private String outputName(int slot, Set<String> shadowed) {
      GlslTranslator.Output output = this.packOutputs.get(slot);
      if (output == null) {
         return "ofFragData" + slot;
      } else {
         return shadowed.contains(output.name()) ? "ofOwn_" + output.name() : output.name();
      }
   }

   private String declareOpaque(TranslatedUnit.Uniform sampler) {
      String memory = this.memoryQualifiers.getOrDefault(sampler.name(), "");
      String tail = (memory.isEmpty() ? "" : memory + " ") + "uniform " + sampler.declaration() + ";";
      return !LegacyGlsl.isImageType(sampler.type())
         ? tail
         : Optional.ofNullable(this.imageFormats.get(sampler.name()))
            .or(() -> CustomImages.layoutFormat(sampler.name()))
            .map(format -> "layout(" + format + ") " + tail)
            .orElse(tail);
   }

   private static String outDeclaration(String name, String qualified) {
      int type = qualified.lastIndexOf(32);
      return type < 0 ? "out " + qualified + " " + name + ";" : qualified.substring(0, type) + " out " + qualified.substring(type + 1) + " " + name + ";";
   }

   private static String initialiser(String name, String qualified) {
      int type = qualified.lastIndexOf(32);
      return name + " = " + qualified.substring(type + 1) + "(0);";
   }
}
