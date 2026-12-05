package dev.velorium.mixin.access;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({RenderTarget.class})
public interface RenderTargetAccessor {
   @Accessor("colorTexture")
   GpuTexture velorium$colorTexture();

   @Accessor("colorTexture")
   void velorium$colorTexture(GpuTexture var1);

   @Accessor("colorTextureView")
   GpuTextureView velorium$colorTextureView();

   @Accessor("colorTextureView")
   void velorium$colorTextureView(GpuTextureView var1);

   @Accessor("depthTexture")
   GpuTexture velorium$depthTexture();

   @Accessor("depthTexture")
   void velorium$depthTexture(GpuTexture var1);

   @Accessor("depthTextureView")
   GpuTextureView velorium$depthTextureView();

   @Accessor("depthTextureView")
   void velorium$depthTextureView(GpuTextureView var1);
}
