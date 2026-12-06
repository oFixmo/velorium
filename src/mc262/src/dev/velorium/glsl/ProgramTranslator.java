package dev.velorium.glsl;

import dev.velorium.pack.model.AlphaTest;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.source.IncludeExpander;
import dev.velorium.pack.texture.CustomStorage;
import dev.velorium.pack.texture.VolumeAtlas;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class ProgramTranslator {
   private static final List<ProgramStage> PIPELINE_ORDER = List.of(
      ProgramStage.VERTEX,
      ProgramStage.TESSELLATION_CONTROL,
      ProgramStage.TESSELLATION_EVALUATION,
      ProgramStage.GEOMETRY,
      ProgramStage.FRAGMENT,
      ProgramStage.COMPUTE
   );

   private ProgramTranslator() {
   }

   public static ProgramTranslator.TranslatedProgram translate(Map<ProgramStage, IncludeExpander.ExpandedUnit> units, String program) {
      return translate(units, VertexInputs.WORLD, program);
   }

   public static ProgramTranslator.TranslatedProgram translate(Map<ProgramStage, IncludeExpander.ExpandedUnit> units, boolean fullscreen) {
      return translate(units, fullscreen ? VertexInputs.FULLSCREEN : VertexInputs.WORLD, "");
   }

   public static ProgramTranslator.TranslatedProgram translate(Map<ProgramStage, IncludeExpander.ExpandedUnit> units, VertexInputs inputs, String program) {
      return translate(units, inputs, AlphaTest.OFF, program);
   }

   public static ProgramTranslator.TranslatedProgram translate(
      Map<ProgramStage, IncludeExpander.ExpandedUnit> units, VertexInputs inputs, AlphaTest alphaTest, String program
   ) {
      return translate(units, inputs, alphaTest, false, program);
   }

   public static ProgramTranslator.TranslatedProgram translate(
      Map<ProgramStage, IncludeExpander.ExpandedUnit> units, VertexInputs inputs, AlphaTest alphaTest, boolean coverage, String program
   ) {
      return translate(units, inputs, inputs.elements(), alphaTest, coverage, program, Map.of());
   }

   public static Set<String> reads(
      IncludeExpander.ExpandedUnit vertex, VertexInputs inputs, AlphaTest alphaTest, boolean coverage, String program, Map<String, VolumeAtlas> volumes
   ) {
      long began = System.nanoTime();

      Set var8;
      try {
         var8 = GlslTranslator.prepare(vertex, ProgramStage.VERTEX, inputs, inputs.elements(), alphaTest, coverage, program, volumes).reads();
      } finally {
         LoadClock.translation(System.nanoTime() - began);
      }

      return var8;
   }

   public static ProgramTranslator.TranslatedProgram translate(
      Map<ProgramStage, IncludeExpander.ExpandedUnit> units, VertexInputs inputs, List<String> boundElements, AlphaTest alphaTest, String program
   ) {
      return translate(units, inputs, boundElements, alphaTest, false, program, Map.of());
   }

   public static ProgramTranslator.TranslatedProgram translate(
      Map<ProgramStage, IncludeExpander.ExpandedUnit> units,
      VertexInputs inputs,
      List<String> boundElements,
      AlphaTest alphaTest,
      boolean coverage,
      String program,
      Map<String, VolumeAtlas> volumes
   ) {
      long began = System.nanoTime();

      ProgramTranslator.TranslatedProgram built;
      try {
         String key = TranslationCache.keyOf(units, inputs, boundElements, alphaTest, coverage, program, volumes);
         ProgramTranslator.TranslatedProgram served = TranslationCache.lookup(key, inputs);
         if (served == null) {
            built = translated(units, inputs, boundElements, alphaTest, coverage, program, volumes);
            TranslationCache.store(key, built);
            return declared(built);
         }

         built = declared(served);
      } finally {
         LoadClock.translation(System.nanoTime() - began);
      }

      return built;
   }

   private static ProgramTranslator.TranslatedProgram declared(ProgramTranslator.TranslatedProgram program) {
      program.stages().values().forEach(stage -> stage.notes().storageBlocks().forEach(block -> CustomStorage.declare(block.name(), block.binding())));
      return program;
   }

   private static ProgramTranslator.TranslatedProgram translated(
      Map<ProgramStage, IncludeExpander.ExpandedUnit> units,
      VertexInputs inputs,
      List<String> boundElements,
      AlphaTest alphaTest,
      boolean coverage,
      String program,
      Map<String, VolumeAtlas> volumes
   ) {
      Map<ProgramStage, GlslTranslator.Stage> prepared = new LinkedHashMap<>();

      for (ProgramStage stage : PIPELINE_ORDER) {
         IncludeExpander.ExpandedUnit unit = units.get(stage);
         if (unit != null) {
            prepared.put(stage, GlslTranslator.prepare(unit, stage, inputs, boundElements, alphaTest, coverage, program, volumes));
         }
      }

      if (prepared.containsKey(ProgramStage.GEOMETRY)) {
         GlslTranslator.Stage vertex = prepared.get(ProgramStage.VERTEX);
         if (vertex != null) {
            vertex.dropDepthEpilogue();
         }
      }

      if (prepared.containsKey(ProgramStage.VERTEX)) {
         Set<String> provided = new LinkedHashSet<>();

         for (ProgramStage stagex : PIPELINE_ORDER) {
            GlslTranslator.Stage prepare = prepared.get(stagex);
            if (prepare != null) {
               if (stagex != ProgramStage.VERTEX) {
                  prepare.dropUnprovidedInputs(provided);
               }

               provided.addAll(prepare.provides());
            }
         }

         owed(prepared);
         withheld(prepared);
      }

      Map<String, TranslatedUnit.Uniform> uniforms = new LinkedHashMap<>();
      Map<String, TranslatedUnit.Uniform> samplers = new LinkedHashMap<>();
      Map<String, String> memoryQualifiers = new LinkedHashMap<>();
      Map<String, String> imageFormats = new LinkedHashMap<>();
      Map<String, String> synthesized = new LinkedHashMap<>();
      Set<String> varyings = new LinkedHashSet<>();

      for (GlslTranslator.Stage stagexx : prepared.values()) {
         varyings.addAll(stagexx.varyings());
      }

      for (GlslTranslator.Stage stagexx : prepared.values()) {
         stagexx.makesOverlayColour(varyings);
      }

      for (GlslTranslator.Stage stagexx : prepared.values()) {
         synthesized.putAll(stagexx.synthesized());
         stagexx.uniforms().forEach(uniform -> uniforms.putIfAbsent(uniform.name(), uniform));
         stagexx.samplers().forEach(sampler -> samplers.putIfAbsent(sampler.name(), sampler));
         stagexx.memoryQualifiers().forEach(memoryQualifiers::putIfAbsent);
         stagexx.imageFormats().forEach(imageFormats::putIfAbsent);
      }

      Set<String> sampled = new LinkedHashSet<>();

      for (GlslTranslator.Stage stagexx : prepared.values()) {
         sampled.addAll(stagexx.sampled());
      }

      List<TranslatedUnit.Uniform> block = fixedFunctionFirst(uniforms);
      List<TranslatedUnit.Uniform> bound = sampledFirst(samplers, sampled);
      Set<String> elements = clashingElements(prepared, inputs);
      Map<ProgramStage, TranslatedUnit> translated = new LinkedHashMap<>();
      prepared.forEach((stagexx, prepare) -> {
         Set<String> shadowed = new LinkedHashSet<>(elements);
         shadowed.addAll(shadowedBy(prepare, block));
         translated.put(stagexx, prepare.render(block, bound, varyings, shadowed, memoryQualifiers, imageFormats));
      });
      return new ProgramTranslator.TranslatedProgram(Map.copyOf(translated), block, bound, Set.copyOf(sampled), Map.copyOf(synthesized), inputs);
   }

   private static void owed(Map<ProgramStage, GlslTranslator.Stage> prepared) {
      GlslTranslator.Stage previous = null;

      for (GlslTranslator.Stage stage : prepared.values()) {
         if (previous != null) {
            Map<String, String> declarations = stage.unprovided();
            if (!declarations.isEmpty()) {
               previous.owe(declarations);
            }
         }

         previous = stage;
      }
   }

   private static void withheld(Map<ProgramStage, GlslTranslator.Stage> prepared) {
      GlslTranslator.Stage previous = null;

      for (Entry<ProgramStage, GlslTranslator.Stage> entry : prepared.entrySet()) {
         if (entry.getKey() != ProgramStage.COMPUTE) {
            if (previous != null) {
               previous.withhold(entry.getValue().requires());
            }

            previous = entry.getValue();
         }
      }
   }

   private static Set<String> clashingElements(Map<ProgramStage, GlslTranslator.Stage> prepared, VertexInputs inputs) {
      Set<String> clashing = new LinkedHashSet<>();

      for (String element : inputs.elements()) {
         if (prepared.values().stream().anyMatch(stage -> stage.declared().contains(element))) {
            clashing.add(element);
         }
      }

      return clashing;
   }

   private static Set<String> shadowedBy(GlslTranslator.Stage stage, List<TranslatedUnit.Uniform> block) {
      Set<String> shadowed = new LinkedHashSet<>();

      for (TranslatedUnit.Uniform member : block) {
         if (stage.declared().contains(member.name()) && !stage.lifted().contains(member.name())) {
            shadowed.add(member.name());
         }
      }

      return shadowed;
   }

   private static List<TranslatedUnit.Uniform> fixedFunctionFirst(Map<String, TranslatedUnit.Uniform> uniforms) {
      List<TranslatedUnit.Uniform> block = new ArrayList<>();

      for (String name : LegacyGlsl.FIXED_FUNCTION_MEMBERS.keySet()) {
         TranslatedUnit.Uniform member = uniforms.get(name);
         if (member != null) {
            block.add(member);
         }
      }

      for (Entry<String, TranslatedUnit.Uniform> member : uniforms.entrySet()) {
         if (!LegacyGlsl.FIXED_FUNCTION_MEMBERS.containsKey(member.getKey())) {
            block.add(member.getValue());
         }
      }

      return List.copyOf(block);
   }

   private static List<TranslatedUnit.Uniform> sampledFirst(Map<String, TranslatedUnit.Uniform> samplers, Set<String> sampled) {
      List<TranslatedUnit.Uniform> bound = new ArrayList<>();

      for (TranslatedUnit.Uniform sampler : samplers.values()) {
         if (sampled.contains(sampler.name())) {
            bound.add(sampler);
         }
      }

      for (TranslatedUnit.Uniform samplerx : samplers.values()) {
         if (!sampled.contains(samplerx.name())) {
            bound.add(samplerx);
         }
      }

      return List.copyOf(bound);
   }

   public record TranslatedProgram(
      Map<ProgramStage, TranslatedUnit> stages,
      List<TranslatedUnit.Uniform> uniforms,
      List<TranslatedUnit.Uniform> samplers,
      Set<String> sampled,
      Map<String, String> synthesized,
      VertexInputs inputs
   ) {
   }
}
