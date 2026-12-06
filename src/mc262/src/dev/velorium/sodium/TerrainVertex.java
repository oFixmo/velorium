package dev.velorium.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;

public interface TerrainVertex {
   int veloriumBlockId();

   void veloriumBlockId(int var1);

   int veloriumBlockOrigin();

   void veloriumBlockOrigin(int var1);

   static Vertex[] stamp(Vertex[] vertices, int id) {
      for (Vertex vertex : vertices) {
         ((TerrainVertex)vertex).veloriumBlockId(id);
      }

      return vertices;
   }

   static Vertex[] stampOrigin(Vertex[] vertices, int packed) {
      for (Vertex vertex : vertices) {
         ((TerrainVertex)vertex).veloriumBlockOrigin(packed);
      }

      return vertices;
   }

   static int pack(int x, int y, int z, int emission) {
      return x & 15 | (y & 15) << 8 | (z & 15) << 16 | (emission & 0xFF) << 24;
   }

   static int origin(int packed, int axis) {
      return packed >> axis * 8 & 0xFF;
   }

   static int emission(int packed) {
      return packed >>> 24 & 0xFF;
   }
}
