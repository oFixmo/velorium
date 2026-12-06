package dev.velorium.mixin.sodium;

import dev.velorium.sodium.TerrainVertex;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   value = {Vertex.class},
   remap = false
)
public abstract class ChunkVertexMixin implements TerrainVertex {
   @Unique
   private int velorium$blockId;
   @Unique
   private int velorium$blockOrigin;

   @Override
   public int veloriumBlockId() {
      return this.velorium$blockId;
   }

   @Override
   public void veloriumBlockId(int id) {
      this.velorium$blockId = id;
   }

   @Override
   public int veloriumBlockOrigin() {
      return this.velorium$blockOrigin;
   }

   @Override
   public void veloriumBlockOrigin(int packed) {
      this.velorium$blockOrigin = packed;
   }

   @Inject(
      method = {"copyVertexTo"},
      at = {@At("TAIL")},
      require = 1
   )
   private static void velorium$copyId(Vertex from, Vertex to, CallbackInfo callback) {
      ((TerrainVertex)to).veloriumBlockId(((TerrainVertex)from).veloriumBlockId());
      ((TerrainVertex)to).veloriumBlockOrigin(((TerrainVertex)from).veloriumBlockOrigin());
   }
}
