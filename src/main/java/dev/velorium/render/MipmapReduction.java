package dev.velorium.render;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.velorium.mixin.access.CommandEncoderAccessor;

final class MipmapReduction {
   private MipmapReduction() {
   }

   static boolean generate(CommandEncoder encoder, TargetSurface surface) {
      if (surface == null || surface.levels() <= 1) {
         return false;
      } else if (!generate(encoder, surface.texture())) {
         return false;
      } else {
         surface.chainWritten(true);
         return true;
      }
   }

   static boolean generate(CommandEncoder encoder, GpuTexture texture) {
      if (texture != null && texture.getMipLevels() > 1) {
         GeometryHold.flush(() -> "a mip chain being filled");
         return ((CommandEncoderAccessor)encoder).velorium$backend() instanceof MipmapCommands commands && commands.velorium$generateMipmaps(texture);
      } else {
         return false;
      }
   }
}
