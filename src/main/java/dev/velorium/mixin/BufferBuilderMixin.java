package dev.velorium.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import dev.velorium.mixin.access.ByteBufferBuilderAccessor;
import dev.velorium.render.EntityFrame;
import dev.velorium.render.EntityIdentifiers;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({BufferBuilder.class})
public abstract class BufferBuilderMixin {
   @Shadow
   @Final
   private VertexFormat format;
   @Shadow
   @Final
   private ByteBufferBuilder buffer;
   @Unique
   private int velorium$midTexCoord;
   @Unique
   private int velorium$identifiers;
   @Unique
   private int velorium$midBlock;
   @Unique
   private int velorium$tangent;
   @Unique
   private int velorium$position;
   @Unique
   private int velorium$texCoord;
   @Unique
   private int velorium$normal;
   @Unique
   private int velorium$corners;
   @Unique
   @Nullable
   private long[] velorium$corner;
   @Unique
   private int velorium$written;
   @Unique
   @Nullable
   private float[] velorium$read;
   @Unique
   @Nullable
   private float[] velorium$face;

   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$findElements(ByteBufferBuilder buffer, PrimitiveTopology topology, VertexFormat format, CallbackInfo callback) {
      this.velorium$midTexCoord = -1;
      int midTexCoord = this.velorium$offsetOf("MidTexCoord");
      if (midTexCoord >= 0) {
         int tangent = this.velorium$offsetOf("Tangent");
         int position = this.velorium$offsetOf("Position");
         int texCoord = this.velorium$offsetOf("UV0");
         int normal = this.velorium$offsetOf("Normal");
         if (tangent >= 0 && position >= 0 && texCoord >= 0 && normal >= 0) {
            this.velorium$identifiers = this.velorium$offsetOf("EntityIds");
            this.velorium$midBlock = this.velorium$offsetOf("MidBlock");
            this.velorium$midTexCoord = midTexCoord;
            this.velorium$tangent = tangent;
            this.velorium$position = position;
            this.velorium$texCoord = texCoord;
            this.velorium$normal = normal;

            this.velorium$corners = switch (topology) {
               case QUADS -> 4;
               case TRIANGLES -> 3;
               default -> 0;
            };
            this.velorium$corner = new long[4];
            this.velorium$read = new float[20];
            this.velorium$face = new float[3];
         }
      }
   }

   @Inject(
      method = {"beginVertex"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$writeVertex(CallbackInfoReturnable<Long> callback) {
      if (this.velorium$midTexCoord >= 0) {
         this.velorium$fill();
         long pointer = callback.getReturnValueJ();
         if (this.velorium$identifiers >= 0) {
            long identifiers = pointer + this.velorium$identifiers;
            MemoryUtil.memPutShort(identifiers, (short)EntityIdentifiers.entity());
            MemoryUtil.memPutShort(identifiers + 2L, (short)EntityIdentifiers.blockEntity());
            MemoryUtil.memPutShort(identifiers + 4L, (short)EntityIdentifiers.item());
            MemoryUtil.memPutShort(identifiers + 6L, (short)0);
         }

         if (this.velorium$midBlock >= 0) {
            MemoryUtil.memPutInt(pointer + this.velorium$midBlock, 0);
         }

         MemoryUtil.memPutFloat(pointer + this.velorium$midTexCoord, 0.0F);
         MemoryUtil.memPutFloat(pointer + this.velorium$midTexCoord + 4L, 0.0F);
         MemoryUtil.memPutInt(pointer + this.velorium$tangent, EntityFrame.FLAT);
         long[] corner = this.velorium$corner;
         if (corner != null && this.velorium$corners > 0) {
            corner[this.velorium$written++] = pointer - ((ByteBufferBuilderAccessor)this.buffer).velorium$pointer();
         }
      }
   }

   @Inject(
      method = {"build"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$finishPolygon(CallbackInfoReturnable<MeshData> callback) {
      if (this.velorium$midTexCoord >= 0) {
         this.velorium$fill();
      }
   }

   @Unique
   private void velorium$fill() {
      long[] corner = this.velorium$corner;
      float[] read = this.velorium$read;
      float[] face = this.velorium$face;
      int corners = this.velorium$corners;
      if (corner != null && read != null && face != null && corners != 0 && this.velorium$written >= corners) {
         this.velorium$written = 0;
         long base = ((ByteBufferBuilderAccessor)this.buffer).velorium$pointer();
         float midU = 0.0F;
         float midV = 0.0F;

         for (int at = 0; at < corners; at++) {
            long vertex = base + corner[at];
            int into = at * 5;
            read[into] = MemoryUtil.memGetFloat(vertex + this.velorium$position);
            read[into + 1] = MemoryUtil.memGetFloat(vertex + this.velorium$position + 4L);
            read[into + 2] = MemoryUtil.memGetFloat(vertex + this.velorium$position + 8L);
            read[into + 3] = MemoryUtil.memGetFloat(vertex + this.velorium$texCoord);
            read[into + 4] = MemoryUtil.memGetFloat(vertex + this.velorium$texCoord + 4L);
            midU += read[into + 3];
            midV += read[into + 4];
         }

         midU /= corners;
         midV /= corners;
         if (this.velorium$midBlock >= 0) {
            for (int at = 0; at < corners; at++) {
               MemoryUtil.memPutInt(base + corner[at] + this.velorium$midBlock, velorium$midBlock(read[at * 5], read[at * 5 + 1], read[at * 5 + 2]));
            }
         }

         if (corners == 4) {
            this.velorium$fillQuad(base, corner, read, face, midU, midV);
         } else {
            for (int at = 0; at < corners; at++) {
               long vertex = base + corner[at];
               int normal = MemoryUtil.memGetInt(vertex + this.velorium$normal);
               this.velorium$write(
                  vertex,
                  midU,
                  midV,
                  EntityFrame.tangent(
                     EntityFrame.unpack(normal, 0),
                     EntityFrame.unpack(normal, 1),
                     EntityFrame.unpack(normal, 2),
                     true,
                     read[0],
                     read[1],
                     read[2],
                     read[3],
                     read[4],
                     read[5],
                     read[6],
                     read[7],
                     read[8],
                     read[9],
                     read[10],
                     read[11],
                     read[12],
                     read[13],
                     read[14]
                  )
               );
            }
         }
      }
   }

   @Unique
   private void velorium$fillQuad(long base, long[] corner, float[] read, float[] face, float midU, float midV) {
      if (!EntityFrame.faceNormal(face, read[0], read[1], read[2], read[5], read[6], read[7], read[10], read[11], read[12], read[15], read[16], read[17])) {
         int given = MemoryUtil.memGetInt(base + corner[0] + this.velorium$normal);
         face[0] = EntityFrame.unpack(given, 0);
         face[1] = EntityFrame.unpack(given, 1);
         face[2] = EntityFrame.unpack(given, 2);
      } else if (this.velorium$midBlock >= 0) {
         int normal = EntityFrame.pack(face[0], face[1], face[2], 0.0F);

         for (int at = 0; at < 4; at++) {
            MemoryUtil.memPutInt(base + corner[at] + this.velorium$normal, normal);
         }
      }

      int tangent = EntityFrame.tangent(
         face[0],
         face[1],
         face[2],
         false,
         read[0],
         read[1],
         read[2],
         read[3],
         read[4],
         read[5],
         read[6],
         read[7],
         read[8],
         read[9],
         read[10],
         read[11],
         read[12],
         read[13],
         read[14]
      );

      for (int at = 0; at < 4; at++) {
         this.velorium$write(base + corner[at], midU, midV, tangent);
      }
   }

   @Unique
   private void velorium$write(long vertex, float midU, float midV, int tangent) {
      MemoryUtil.memPutFloat(vertex + this.velorium$midTexCoord, midU);
      MemoryUtil.memPutFloat(vertex + this.velorium$midTexCoord + 4L, midV);
      MemoryUtil.memPutInt(vertex + this.velorium$tangent, tangent);
   }

   @Unique
   private static int velorium$midBlock(float x, float y, float z) {
      return (int)((0.5F - x) * 64.0F) & 0xFF | ((int)((0.5F - y) * 64.0F) & 0xFF) << 8 | ((int)((0.5F - z) * 64.0F) & 0xFF) << 16 | 0xFF000000;
   }

   @Unique
   private int velorium$offsetOf(String element) {
      VertexFormatElement found = this.format.getElement(element);
      return found == null ? -1 : found.offset();
   }
}
