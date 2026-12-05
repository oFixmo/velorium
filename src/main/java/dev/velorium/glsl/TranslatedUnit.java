package dev.velorium.glsl;

import dev.velorium.pack.model.ProgramStage;
import java.util.List;

public record TranslatedUnit(
   String entry,
   ProgramStage stage,
   String text,
   TranslatedUnit.Notes notes,
   List<Integer> drawBuffers,
   List<TranslatedUnit.Uniform> blockMembers,
   List<TranslatedUnit.Uniform> samplers
) {
   public record Notes(
      int fragmentOutputs,
      int dynamicFragData,
      int uniformConflicts,
      int shadowCalls,
      int unwrappedShadow,
      int strippedExtensions,
      int depthEpilogue,
      int alphaEpilogue,
      int coverage,
      int depthLookups,
      int parameterLookups,
      int pinnedLookups,
      int unpinnedParameterLookups,
      int fragCoordZ,
      int fragCoordXyz,
      int fragCoordUnhandled,
      int fragDepthWrites,
      int fragDepthUnhandled,
      List<String> conflictNames,
      List<String> comparedSamplers,
      List<String> hardwareCompared,
      List<String> retypedSamplers,
      List<TranslatedUnit.StorageBlock> storageBlocks,
      int volumeLookups,
      int volumesLeftAlone,
      int trigCalls,
      int gameTextureMatrix,
      int gameModelView
   ) {
   }

   public record StorageBlock(String name, int binding) {
   }

   public record Uniform(String name, String type, String declaration) {
      public static TranslatedUnit.Uniform of(String name, String declaration) {
         int space = declaration.indexOf(32);
         return new TranslatedUnit.Uniform(name, space < 0 ? declaration : declaration.substring(0, space), declaration);
      }
   }
}
