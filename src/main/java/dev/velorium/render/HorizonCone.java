package dev.velorium.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.velorium.Velorium;
import net.minecraft.client.Minecraft;

final class HorizonCone {
   private static final float TOP = 16.0F;
   private static final float BOTTOM = -16.0F;
   private static final int SIDES = 8;
   private static final int VERTICES = 10;
   private static final int MAX_RADIUS = 256;
   private static final String LABEL = "Velorium horizon cone";
   private GpuBuffer buffer;
   private int radius;
   private boolean drew;
   private boolean refused;

   void update(GpuDevice device) {
      int wanted = radius();
      if (this.buffer == null || this.radius != wanted) {
         this.release();
         this.radius = wanted;
         int bytes = 10 * DefaultVertexFormat.POSITION.getVertexSize();
         ByteBufferBuilder sink = ByteBufferBuilder.exactlySized(bytes);

         try {
            BufferBuilder builder = new BufferBuilder(sink, PrimitiveTopology.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
            build(builder, wanted);
            MeshData mesh = builder.buildOrThrow();

            try {
               this.buffer = device.createBuffer(() -> "Velorium horizon cone", 32, mesh.vertexBuffer());
            } catch (Throwable var11) {
               if (mesh != null) {
                  try {
                     mesh.close();
                  } catch (Throwable var10) {
                     var11.addSuppressed(var10);
                  }
               }

               throw var11;
            }

            if (mesh != null) {
               mesh.close();
            }
         } catch (Throwable var12) {
            if (sink != null) {
               try {
                  sink.close();
               } catch (Throwable var9) {
                  var12.addSuppressed(var9);
               }
            }

            throw var12;
         }

         if (sink != null) {
            sink.close();
         }
      }
   }

   void draw(RenderPass pass, String program, TerrainDraw.Mask world) {
      if (this.buffer != null && world == TerrainDraw.Mask.WRITTEN) {
         pass.setVertexBuffer(0, this.buffer.slice());
         pass.draw(10, 1, 0, 0);
         if (!this.drew) {
            this.drew = true;
            Velorium.logger()
               .info(
                  "The horizon cone is drawn with {}, {} walls out to {} blocks between y {} and y {}, which is the band the game's own sky leaves bare",
                  new Object[]{program, 8, this.radius, -16.0F, 16.0F}
               );
         }
      } else {
         if (world == TerrainDraw.Mask.ABSENT && !this.refused) {
            this.refused = true;
            Velorium.logger()
               .info(
                  "The horizon cone is not drawn: the world's opaque geometry does not mark the pixels it wrote, so its picture reaches the pack's target through the scene seed, and a cone would cut it out of the seed"
               );
         }
      }
   }

   void release() {
      if (this.buffer != null) {
         this.buffer.close();
         this.buffer = null;
      }

      this.radius = 0;
      this.drew = false;
      this.refused = false;
   }

   private static int radius() {
      Minecraft minecraft = Minecraft.getInstance();
      int blocks = minecraft == null ? 256 : minecraft.options.getEffectiveRenderDistance() * 16;
      return Math.min(blocks, 256);
   }

   private static void build(VertexConsumer consumer, int radius) {
      consumer.addVertex(0.0F, -16.0F, 0.0F);

      for (int i = 0; i <= 8; i++) {
         double angle = -i * Math.PI * 2.0 / 8.0;
         consumer.addVertex((float)(radius * Math.cos(angle)), 16.0F, (float)(radius * Math.sin(angle)));
      }
   }
}
