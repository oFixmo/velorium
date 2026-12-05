package dev.velorium.sodium;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.vertex.VertexFormat.Builder;
import dev.velorium.Velorium;
import dev.velorium.glsl.TangentFrame;
import dev.velorium.render.TerrainDraw;
import java.util.Arrays;
import java.util.List;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import org.lwjgl.system.MemoryUtil;

public final class TerrainMesh implements ChunkVertexType {
   private static TerrainMesh built;
   private static boolean broken;
   private static List<String> said;
   private static final float TEXTURE_SCALE = 32768.0F;
   private static final float UNREVERSED_AREA = -1.0F;
   private static final float FLATTENED = 1.0E-20F;
   private static final ThreadLocal<float[]> FRAMES = ThreadLocal.withInitial(() -> new float[7]);
   private final ChunkVertexType inner = ChunkMeshFormats.COMPACT;
   private final ChunkVertexEncoder innerEncoder = this.inner.getEncoder();
   private final ChunkVertexEncoder encoder = this::encode;
   private final int innerStride = this.inner.getVertexFormat().getVertexSize();
   private final List<String> carried;
   private final List<TerrainMesh.Extra> extras;
   private final int[] offsets;
   private final VertexFormat format;
   private final int stride;
   private static final int ABSENT = -1;

   private TerrainMesh(List<String> carried) {
      if (this.innerStride % 4 != 0) {
         throw new IllegalStateException(
            "The chunk mesh is " + this.innerStride + " bytes, which is not a whole number of words, and this engine moves it a word at a time"
         );
      } else {
         for (TerrainMesh.Extra extra : TerrainMesh.Extra.values()) {
            if (extra.format().blockSize() != 4) {
               throw new IllegalStateException(
                  extra.attribute()
                     + " takes "
                     + extra.format().blockSize()
                     + " bytes, and this engine lays out and writes one word for each of the elements it appends"
               );
            }
         }

         this.carried = List.copyOf(carried);
         this.extras = Arrays.stream(TerrainMesh.Extra.values()).filter(extrax -> this.carried.contains(extrax.attribute())).toList();
         this.offsets = new int[TerrainMesh.Extra.values().length];
         Arrays.fill(this.offsets, -1);

         for (int at = 0; at < this.extras.size(); at++) {
            this.offsets[this.extras.get(at).ordinal()] = at * 4;
         }

         this.format = extend(this.inner.getVertexFormat(), this.extras);
         this.stride = this.format.getVertexSize();
      }
   }

   public static synchronized ChunkVertexType current() {
      return built;
   }

   public static synchronized void settle() {
      List<String> asked = broken ? List.of() : TerrainDraw.carried();
      List<String> carried = asked;
      if (asked.stream().noneMatch(TerrainMesh::ours)) {
         carried = List.of();
      }

      if (!carried.isEmpty() && (built == null || !built.carried.equals(carried))) {
         try {
            built = new TerrainMesh(carried);
         } catch (RuntimeException var3) {
            broken = true;
            carried = List.of();
            Velorium.logger().error("This engine cannot extend the chunk mesh, so the terrain keeps Sodium's own and no pack will draw it", var3);
         }
      }

      if (carried.isEmpty()) {
         built = null;
      }

      if (!asked.equals(said)) {
         said = asked;
         if (carried.isEmpty()) {
            if (!broken) {
               List<String> ours = Arrays.stream(TerrainMesh.Extra.values()).map(TerrainMesh.Extra::attribute).toList();
               if (!asked.isEmpty()) {
                  Velorium.logger()
                     .info("This pack's chunk programs read none of {}, so nothing is appended and they draw from the format Sodium gave the mesh", ours);
               } else if (TerrainDraw.asked()) {
                  Velorium.logger()
                     .info(
                        "The pack's own terrain program is wanted and nothing has been published for it, so the mesh keeps the format Sodium gave it and carries none of {}. Either this pack's load never reached its chunk programs, or it serves none of its own, or they had not been read when the chunk renderer was built",
                        ours
                     );
               } else {
                  Velorium.logger()
                     .info("The pack's own terrain program is not wanted, so the mesh keeps the format Sodium gave it and carries none of {}", ours);
               }
            }
         } else {
            Velorium.logger()
               .info(
                  "The chunk mesh carries {} bytes a vertex instead of {}, the difference being what this pack reads and Sodium does not carry: {}",
                  new Object[]{built.stride, built.innerStride, built.extras.stream().map(TerrainMesh.Extra::attribute).toList()}
               );
         }
      }
   }

   private static boolean ours(String attribute) {
      return Arrays.stream(TerrainMesh.Extra.values()).anyMatch(extra -> extra.attribute().equals(attribute));
   }

   public VertexFormat getVertexFormat() {
      return this.format;
   }

   public ChunkVertexEncoder getEncoder() {
      return this.encoder;
   }

   private static VertexFormat extend(VertexFormat base, List<TerrainMesh.Extra> extras) {
      Builder builder = VertexFormat.builder(base.getStepRate());

      for (VertexFormatElement element : base.getElements()) {
         builder.addAttribute(element.name(), element.offset(), element.format().blockSize(), element.format(), 1);
      }

      int at = base.getVertexSize();

      for (TerrainMesh.Extra extra : extras) {
         builder.addAttribute(extra.attribute(), at, extra.format().blockSize(), extra.format(), 1);
         at += 4;
      }

      return builder.build();
   }

   private int offset(TerrainMesh.Extra extra) {
      return this.offsets[extra.ordinal()];
   }

   private long encode(long pointer, int materialBits, Vertex[] vertices, int sectionIndex) {
      this.innerEncoder.write(pointer, materialBits, vertices, sectionIndex);
      int middle = this.offset(TerrainMesh.Extra.MID_TEX_COORD) == -1 ? 0 : midTexCoord(vertices);
      int frame = this.offset(TerrainMesh.Extra.TANGENT_FRAME) == -1 ? 0 : TangentFrame.pack(frame(vertices));
      boolean blockMiddle = this.offset(TerrainMesh.Extra.MID_BLOCK) != -1;

      for (int at = vertices.length - 1; at >= 0; at--) {
         long from = pointer + (long)at * this.innerStride;
         long to = pointer + (long)at * this.stride;

         for (int word = at == 0 ? -1 : this.innerStride - 4; word >= 0; word -= 4) {
            MemoryUtil.memPutInt(to + word, MemoryUtil.memGetInt(from + word));
         }

         long extra = to + this.innerStride;
         this.write(extra, TerrainMesh.Extra.BLOCK_ID, ((TerrainVertex)vertices[at]).veloriumBlockId() & 8388607);
         this.write(extra, TerrainMesh.Extra.MID_TEX_COORD, middle);
         this.write(extra, TerrainMesh.Extra.MID_BLOCK, blockMiddle ? midBlock(vertices[at]) : 0);
         this.write(extra, TerrainMesh.Extra.TANGENT_FRAME, frame);
         this.write(extra, TerrainMesh.Extra.TINT_AND_AO, ColorABGR.withAlpha(vertices[at].color, vertices[at].ao));
      }

      return pointer + (long)vertices.length * this.stride;
   }

   private void write(long extra, TerrainMesh.Extra element, int value) {
      int at = this.offset(element);
      if (at != -1) {
         MemoryUtil.memPutInt(extra + at, value);
      }
   }

   private static float[] frame(Vertex[] vertices) {
      float[] frame = FRAMES.get();
      frame[0] = 0.0F;
      frame[1] = 0.0F;
      frame[2] = 0.0F;
      frame[6] = handedness(-1.0F);

      for (int at = 0; at < vertices.length; at++) {
         Vertex current = vertices[at];
         Vertex next = vertices[(at + 1) % vertices.length];
         frame[0] += (current.y - next.y) * (current.z + next.z);
         frame[1] += (current.z - next.z) * (current.x + next.x);
         frame[2] += (current.x - next.x) * (current.y + next.y);
      }

      normalise(frame, 0);
      if (!tangent(frame, vertices[0], vertices[1], vertices[2]) && !tangent(frame, vertices[2], vertices[3], vertices[0])) {
         perpendicular(frame);
      }

      orthogonalise(frame);
      return frame;
   }

   private static void orthogonalise(float[] frame) {
      float along = frame[0] * frame[3] + frame[1] * frame[4] + frame[2] * frame[5];
      frame[3] -= frame[0] * along;
      frame[4] -= frame[1] * along;
      frame[5] -= frame[2] * along;
      if (frame[3] * frame[3] + frame[4] * frame[4] + frame[5] * frame[5] > 1.0E-20F) {
         normalise(frame, 3);
      } else {
         basis(frame);
      }
   }

   private static void basis(float[] frame) {
      float side = frame[2] >= 0.0F ? 1.0F : -1.0F;
      float scale = -1.0F / (side + frame[2]);
      frame[3] = 1.0F + side * frame[0] * frame[0] * scale;
      frame[4] = side * frame[0] * frame[1] * scale;
      frame[5] = -side * frame[0];
      normalise(frame, 3);
   }

   private static boolean tangent(float[] frame, Vertex a, Vertex b, Vertex c) {
      float dv1 = b.v - a.v;
      float dv2 = c.v - a.v;
      float area = (b.u - a.u) * dv2 - (c.u - a.u) * dv1;
      if (Math.abs(area) < 1.0E-9F) {
         return false;
      } else {
         frame[6] = handedness(area);
         float scale = 1.0F / area;
         frame[3] = ((b.x - a.x) * dv2 - (c.x - a.x) * dv1) * scale;
         frame[4] = ((b.y - a.y) * dv2 - (c.y - a.y) * dv1) * scale;
         frame[5] = ((b.z - a.z) * dv2 - (c.z - a.z) * dv1) * scale;
         if (Math.abs(frame[3]) + Math.abs(frame[4]) + Math.abs(frame[5]) < 1.0E-9F) {
            return false;
         } else {
            normalise(frame, 3);
            return true;
         }
      }
   }

   private static void normalise(float[] frame, int at) {
      float length = (float)Math.sqrt(frame[at] * frame[at] + frame[at + 1] * frame[at + 1] + frame[at + 2] * frame[at + 2]);
      if (length < 1.0E-9F) {
         frame[at] = 0.0F;
         frame[at + 1] = 1.0F;
         frame[at + 2] = 0.0F;
      } else {
         frame[at] /= length;
         frame[at + 1] = frame[at + 1] / length;
         frame[at + 2] = frame[at + 2] / length;
      }
   }

   private static float handedness(float textureArea) {
      return textureArea < 0.0F ? 1.0F : -1.0F;
   }

   private static void perpendicular(float[] frame) {
      boolean upright = Math.abs(frame[1]) < Math.abs(frame[0]);
      frame[3] = upright ? -frame[2] : 0.0F;
      frame[4] = upright ? 0.0F : frame[2];
      frame[5] = upright ? frame[0] : -frame[1];
      normalise(frame, 3);
   }

   private static int midBlock(Vertex vertex) {
      int origin = ((TerrainVertex)vertex).veloriumBlockOrigin();
      return offset(TerrainVertex.origin(origin, 0), vertex.x) & 0xFF
         | (offset(TerrainVertex.origin(origin, 1), vertex.y) & 0xFF) << 8
         | (offset(TerrainVertex.origin(origin, 2), vertex.z) & 0xFF) << 16
         | TerrainVertex.emission(origin) << 24;
   }

   private static int offset(int block, float vertex) {
      return (int)Math.floor((block + 0.5F - vertex) * 64.0F);
   }

   private static int midTexCoord(Vertex[] vertices) {
      if (vertices.length == 0) {
         return 0;
      } else {
         float u = 0.0F;
         float v = 0.0F;

         for (Vertex vertex : vertices) {
            u += vertex.u;
            v += vertex.v;
         }

         u /= vertices.length;
         v /= vertices.length;
         return Math.round(u * 32768.0F) & 65535 | (Math.round(v * 32768.0F) & 65535) << 16;
      }
   }

   private static enum Extra {
      BLOCK_ID("a_BlockId", GpuFormat.R32_UINT),
      MID_TEX_COORD("a_MidTexCoord", GpuFormat.RG16_UINT),
      MID_BLOCK("a_MidBlock", GpuFormat.RGBA8_SINT),
      TANGENT_FRAME("a_TangentFrame", GpuFormat.R32_UINT),
      TINT_AND_AO("a_TintAndAo", GpuFormat.RGBA8_UNORM);

      private final String attribute;
      private final GpuFormat format;

      private Extra(String attribute, GpuFormat format) {
         this.attribute = attribute;
         this.format = format;
      }

      String attribute() {
         return this.attribute;
      }

      GpuFormat format() {
         return this.format;
      }
   }
}
