package dev.velorium.render;

import com.mojang.renderpearl.api.textures.GpuTexture;

public interface MipmapCommands {
   boolean velorium$generateMipmaps(GpuTexture var1);

   boolean velorium$viewport(int var1, int var2);
}
