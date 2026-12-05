package dev.velorium.mixin.access;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({RenderPipeline.class})
public interface RenderPipelineAccessor {
   @Accessor("vertexFormatPerBuffer")
   List<VertexFormat> velorium$declaredFormats();
}
