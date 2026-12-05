package dev.velorium.mixin.sodium;

import dev.velorium.render.BlockStateIds;
import dev.velorium.sodium.TerrainVertex;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(
   value = {BlockRenderer.class},
   remap = false
)
public abstract class BlockRendererMixin extends AbstractBlockRenderContext {
   @Unique
   private BlockState velorium$stampedState;
   @Unique
   private long velorium$stampedAt = Long.MIN_VALUE;
   @Unique
   private int velorium$stampedId = 0;
   @Unique
   private int velorium$stampedOrigin;

   @ModifyArg(
      method = {"bufferQuad"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V"
      ),
      index = 0,
      require = 1
   )
   private Vertex[] velorium$id(Vertex[] vertices) {
      return this.velorium$stamp(vertices);
   }

   @ModifyArg(
      method = {"bufferQuad"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/TranslucentGeometryCollector;appendQuad([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;Lnet/caffeinemc/mods/sodium/client/model/quad/properties/ModelQuadFacing;I)Z"
      ),
      index = 0,
      require = 1
   )
   private Vertex[] velorium$sortedId(Vertex[] vertices) {
      return this.velorium$stamp(vertices);
   }

   @Unique
   private Vertex[] velorium$stamp(Vertex[] vertices) {
      BlockState state = this.state;
      long at = this.pos == null ? Long.MIN_VALUE : this.pos.asLong();
      if (state != this.velorium$stampedState || at != this.velorium$stampedAt) {
         this.velorium$stampedState = state;
         this.velorium$stampedAt = at;
         this.velorium$stampedId = state == null ? 0 : BlockStateIds.packed(state);
         this.velorium$stampedOrigin = this.pos == null
            ? 0
            : TerrainVertex.pack(this.pos.getX(), this.pos.getY(), this.pos.getZ(), state == null ? 0 : state.getLightEmission());
      }

      TerrainVertex.stampOrigin(vertices, this.velorium$stampedOrigin);
      return TerrainVertex.stamp(vertices, this.velorium$stampedId);
   }
}
