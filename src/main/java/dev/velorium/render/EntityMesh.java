package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.vertex.VertexFormat.Builder;
import dev.velorium.Velorium;
import dev.velorium.glsl.EntityVertex;
import dev.velorium.glsl.MovingBlockVertex;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;

public final class EntityMesh {
   private static final VertexFormat FORMAT = extend();
   private static final VertexFormat MOVING_BLOCK_FORMAT = extendMovingBlock();
   private static boolean carrying;
   private static boolean said;
   private static boolean widerRefused;
   private static boolean rebuildAsked;

   private EntityMesh() {
   }

   public static VertexFormat format() {
      return FORMAT;
   }

   public static VertexFormat movingBlockFormat() {
      return MOVING_BLOCK_FORMAT;
   }

   public static boolean carrying() {
      return carrying;
   }

   @Nullable
   public static VertexFormat binding(RenderPipeline pipeline, @Nullable VertexFormat declared) {
      if (!carrying) {
         return declared;
      } else {
         boolean entity = declared == DefaultVertexFormat.ENTITY;
         if (entity) {
            return FORMAT;
         } else {
            boolean block = declared == DefaultVertexFormat.BLOCK;
            return block && movingBlock(pipeline) ? MOVING_BLOCK_FORMAT : declared;
         }
      }
   }

   public static boolean movingBlock(RenderPipeline pipeline) {
      return pipeline == RenderPipelines.SOLID_BLOCK || pipeline == RenderPipelines.CUTOUT_BLOCK || pipeline == RenderPipelines.TRANSLUCENT_BLOCK;
   }

   private static boolean asked() {
      return !widerRefused && (EntityDraw.wanted() || HandDraw.wanted());
   }

   static void ask() {
      boolean asked = asked();
      if (asked == carrying) {
         rebuildAsked = false;
      } else {
         Minecraft minecraft = Minecraft.getInstance();
         if (!rebuildAsked && minecraft != null && minecraft.level != null) {
            Velorium.logger()
               .info(
                  "The pack draws the entities or the hand {} now, and the entity mesh only carries these while it does, so the world is built again: {}",
                  asked ? "and did not" : "and did",
                  EntityVertex.APPENDED
               );
            minecraft.levelExtractor.allChanged();
            rebuildAsked = true;
         }
      }
   }

   public static void settle() {
      boolean asked = asked();
      boolean moved = asked != carrying;
      rebuildAsked = false;
      if (!said || moved) {
         said = true;
         carrying = asked;
         if (moved) {
            GpuDevice device = RenderSystem.getDevice();
            List<RenderPipeline> dropped = GraphicsApi.dropEntityPipelines(device);
            if (dropped != null) {
               try {
                  for (RenderPipeline pipeline : dropped) {
                     GraphicsApi.compile(device, pipeline, null);
                  }
               } catch (GpuDeviceLossException var6) {
                  throw var6;
               } catch (RuntimeException var7) {
                  if (!asked) {
                     throw var7;
                  }

                  widerRefused = true;
                  carrying = false;
                  GraphicsApi.dropEntityPipelines(device);
                  HandDraw.stopped();
                  EntityDraw.wanted(false);
                  Velorium.logger()
                     .error(
                        "An entity pipeline of the game did not compile at the wider entity format, so no pack draws the entities or the hand for the rest of this session",
                        var7
                     );
                  return;
               }

               Velorium.logger()
                  .info(
                     "{} entity pipelines of the game carried the previous stride: compiled again at the one now in force, the old ones set aside for the next safe purge",
                     dropped.size()
                  );
            } else {
               Velorium.logger()
                  .info(
                     "The game's entity pipelines were compiled under the previous answer and stand until the next resource reload; this backend takes no eviction, and what the stand costs it is unmeasured"
                  );
            }
         }

         if (!asked) {
            Velorium.logger()
               .info(
                  "Neither the entities nor the hand are drawn by the pack, so the entity mesh keeps the game's own format and carries none of {}",
                  EntityVertex.APPENDED
               );
         } else {
            Velorium.logger()
               .info(
                  "The entity mesh carries {} bytes a vertex instead of {}, the difference being the three identifiers a pack tells one entity, block entity or held item apart by, then the middle of the sprite a polygon is mapped to and the tangent of that mapping: {}",
                  new Object[]{FORMAT.getVertexSize(), DefaultVertexFormat.ENTITY.getVertexSize(), EntityVertex.APPENDED}
               );
            Velorium.logger()
               .info(
                  "A moving block's mesh carries {} bytes a vertex instead of {}, the difference being the terrain elements a pack reads on a block: {}",
                  new Object[]{MOVING_BLOCK_FORMAT.getVertexSize(), DefaultVertexFormat.BLOCK.getVertexSize(), MovingBlockVertex.APPENDED}
               );
         }
      }
   }

   private static VertexFormat extend() {
      Builder builder = VertexFormat.builder(DefaultVertexFormat.ENTITY.getStepRate());

      for (VertexFormatElement element : DefaultVertexFormat.ENTITY.getElements()) {
         builder.addAttribute(element.name(), element.format());
      }

      return builder.addAttribute("EntityIds", GpuFormat.RGBA16_UINT)
         .addAttribute("MidTexCoord", GpuFormat.RG32_FLOAT)
         .addAttribute("Tangent", GpuFormat.RGBA8_SNORM)
         .build();
   }

   private static VertexFormat extendMovingBlock() {
      Builder builder = VertexFormat.builder(DefaultVertexFormat.BLOCK.getStepRate());

      for (VertexFormatElement element : DefaultVertexFormat.BLOCK.getElements()) {
         builder.addAttribute(element.name(), element.format());
      }

      return builder.addAttribute("Normal", GpuFormat.RGBA8_SNORM)
         .addAttribute("MidTexCoord", GpuFormat.RG32_FLOAT)
         .addAttribute("Tangent", GpuFormat.RGBA8_SNORM)
         .addAttribute("MidBlock", GpuFormat.RGBA8_SNORM)
         .build();
   }
}
