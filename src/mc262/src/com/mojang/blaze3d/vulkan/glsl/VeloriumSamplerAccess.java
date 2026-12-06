package com.mojang.blaze3d.vulkan.glsl;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// 26.2 only, Velorium-owned: SpvSampler is package-private in this package,
// so the sampler filtering SamplerReach does on 26.3 through the reflection
// types has to happen from inside the package here. Lives in the 26.2
// overlay tree (src/mc26.2), never in the shared sources.
public final class VeloriumSamplerAccess {
   private VeloriumSamplerAccess() {
   }

   public static IntermediaryShaderModule withoutUnreached(IntermediaryShaderModule module, Set<String> unreached) {
      List<SpvSampler> kept = new ArrayList<>(module.samplers().size());

      for (SpvSampler sampler : module.samplers()) {
         if (!unreached.contains(sampler.name())) {
            kept.add(sampler);
         }
      }

      return kept.size() == module.samplers().size()
         ? module
         : new IntermediaryShaderModule(module.name(), module.spirv(), module.uniformBuffers(), kept, module.outputs(), module.inputs());
   }
}
