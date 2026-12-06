package dev.velorium.mixin.sodium;

import net.caffeinemc.mods.sodium.client.gpu.arena.ArenaAggregator;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// 26.2 only: both Sodium lines for this version hardcode the arena's
// geometry stride from ChunkMeshFormats.COMPACT when the aggregator is
// constructed, so a pack-extended chunk mesh (a wider stride) is refused
// at upload with "Unsupported stride". Sodium's 26.3 line reads the live
// format instead; this redirect does the same here.
@Mixin(
   value = {ArenaAggregator.class},
   remap = false
)
public abstract class MixinArenaAggregator {
   @Redirect(
      method = {"<init>"},
      at = @At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/vertex/VertexFormat;getVertexSize()I"
      ),
      require = 1
   )
   private int velorium$liveStride(com.mojang.blaze3d.vertex.VertexFormat format) {
      ChunkVertexType current = ChunkMeshFormats.getCurrent();
      return current == null ? format.getVertexSize() : current.getVertexFormat().getVertexSize();
   }
}
