package dev.velorium.render;

import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import dev.velorium.Velorium;
import dev.velorium.pack.model.BlendMode;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

final class BlendFunctions {
   private static final Set<String> REFUSED = new LinkedHashSet<>();

   private BlendFunctions() {
   }

   static Optional<BlendFunction> of(BlendMode mode, Optional<BlendFunction> fallback) {
      if (mode == null) {
         return fallback;
      } else if (mode.off()) {
         return Optional.empty();
      } else {
         BlendFactor srcRgb = factor(mode.srcRgb());
         BlendFactor dstRgb = factor(mode.dstRgb());
         BlendFactor srcAlpha = factor(mode.srcAlpha());
         BlendFactor dstAlpha = factor(mode.dstAlpha());
         return srcRgb != null && dstRgb != null && srcAlpha != null && dstAlpha != null
            ? Optional.of(new BlendFunction(srcRgb, dstRgb, srcAlpha, dstAlpha))
            : fallback;
      }
   }

   private static BlendFactor factor(String name) {
      try {
         return BlendFactor.valueOf(name);
      } catch (IllegalArgumentException var2) {
         if (REFUSED.add(name)) {
            Velorium.logger()
               .warn(
                  "A pack asks to blend with {}, which this backend has no factor for, so the programs that ask for it keep the blending the engine would have used",
                  name
               );
         }

         return null;
      }
   }
}
