package dev.velorium.mixin.access;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({RenderPipeline.class})
public interface RenderPipelineAccessor {
   @Accessor("vertexFormatPerBuffer")
   VertexFormat[] velorium$declaredFormats();
}
