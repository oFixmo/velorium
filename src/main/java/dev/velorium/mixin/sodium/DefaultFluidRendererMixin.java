package dev.velorium.mixin.sodium;

import dev.velorium.Velorium;
import dev.velorium.render.BlockStateIds;
import dev.velorium.render.FaceShading;
import dev.velorium.render.TerrainDraw;
import dev.velorium.sodium.TerrainVertex;
import java.util.concurrent.atomic.AtomicInteger;
import net.caffeinemc.mods.sodium.client.model.color.ColorProvider;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.buffers.ChunkModelBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   value = {DefaultFluidRenderer.class},
   remap = false
)
public abstract class DefaultFluidRendererMixin {
   @Unique
   private static final AtomicInteger velorium$said = new AtomicInteger(-1);
   @Unique
   private int velorium$id = 0;
   @Unique
   private int velorium$origin;

   @Inject(
      method = {"render"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$take(
      LevelSlice level,
      BlockState blockState,
      FluidState fluidState,
      BlockPos pos,
      BlockPos origin,
      TranslucentGeometryCollector collector,
      ChunkModelBuilder builder,
      Material material,
      ColorProvider<FluidState> colours,
      FluidModel model,
      CallbackInfo callback
   ) {
      BlockState fluidBlock = fluidState == null ? null : fluidState.createLegacyBlock();
      this.velorium$id = BlockStateIds.packedFluid(fluidBlock);
      this.velorium$origin = pos == null ? 0 : TerrainVertex.pack(pos.getX(), pos.getY(), pos.getZ(), fluidBlock == null ? 0 : fluidBlock.getLightEmission());
      int table = BlockStateIds.generation();
      if (TerrainDraw.asked() && velorium$said.get() != table && velorium$said.getAndSet(table) != table) {
         Velorium.logger()
            .info(
               "The first fluid meshed against block table {} is {} and it carries the packed id {}",
               new Object[]{table, fluidBlock == null ? "nothing" : fluidBlock, this.velorium$id}
            );
      }
   }

   @ModifyArg(
      method = {"render"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/DefaultFluidRenderer;updateQuad(Lnet/caffeinemc/mods/sodium/client/model/quad/ModelQuadViewMutable;Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;Lnet/minecraft/core/BlockPos;Lnet/caffeinemc/mods/sodium/client/model/light/LightPipeline;Lnet/minecraft/core/Direction;Lnet/caffeinemc/mods/sodium/client/model/quad/properties/ModelQuadFacing;FLnet/caffeinemc/mods/sodium/client/model/color/ColorProvider;Lnet/minecraft/world/level/material/FluidState;)V",
         ordinal = 2
      ),
      require = 1
   )
   private float velorium$sideFaceAtFullBrightness(float brightness) {
      return FaceShading.dropped() ? 1.0F : brightness;
   }

   @ModifyArg(
      method = {"writeQuad"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/material/Material;)V"
      ),
      index = 0,
      require = 1
   )
   private Vertex[] velorium$id(Vertex[] vertices) {
      return TerrainVertex.stamp(TerrainVertex.stampOrigin(vertices, this.velorium$origin), this.velorium$id);
   }

   @ModifyArg(
      method = {"writeQuad"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/TranslucentGeometryCollector;appendQuad([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;Lnet/caffeinemc/mods/sodium/client/model/quad/properties/ModelQuadFacing;I)Z"
      ),
      index = 0,
      require = 1
   )
   private Vertex[] velorium$sortedId(Vertex[] vertices) {
      return TerrainVertex.stamp(TerrainVertex.stampOrigin(vertices, this.velorium$origin), this.velorium$id);
   }
}
