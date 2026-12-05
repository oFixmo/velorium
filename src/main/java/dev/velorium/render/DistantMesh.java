package dev.velorium.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat.Builder;
import java.util.List;
import java.util.Map;

public final class DistantMesh {
   private static final Map<String, Integer> OFFSETS = Map.of("vPosition", 0, "meta", 6, "vColor", 8, "irisMaterial", 12, "irisNormal", 13);
   private static final Map<String, GpuFormat> FORMATS = Map.of(
      "vPosition",
      GpuFormat.RGB16_UINT,
      "meta",
      GpuFormat.R16_UINT,
      "vColor",
      GpuFormat.RGBA8_UNORM,
      "irisMaterial",
      GpuFormat.R8_UINT,
      "irisNormal",
      GpuFormat.R8_UINT
   );
   public static final int STRIDE = 16;

   private DistantMesh() {
   }

   static VertexFormat format(List<String> carried) {
      Builder builder = VertexFormat.builder(0);

      for (int index = 0; index < carried.size(); index++) {
         String element = carried.get(index);
         int at = OFFSETS.get(element);
         int next = index + 1 < carried.size() ? OFFSETS.get(carried.get(index + 1)) : 16;
         builder.addAttribute(element, next - at, FORMATS.get(element));
      }

      return builder.build();
   }
}
