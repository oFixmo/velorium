package dev.velorium.sodium;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import dev.velorium.Velorium;
import dev.velorium.pack.program.TerrainPass;
import dev.velorium.render.GeometryHold;
import dev.velorium.render.TerrainDraw;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.world.phys.Vec3;

// 26.2 form: Sodium's drawChunkLayer takes no pass on this line — it
// creates its own through the command encoder, which the GeometryHold
// answers — and there is no prepareChunkRendering; renderLayer updates the
// chunk uniforms itself.
public final class SodiumApi {
   private static boolean refusalSaid;

   private SodiumApi() {
   }

   public static void drawShadowLayer(SodiumWorldRenderer renderer, ChunkSectionLayerGroup group, ChunkRenderMatrices matrices, Vec3 camera, GpuSampler sampler) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      TerrainPass first = group == ChunkSectionLayerGroup.TRANSLUCENT ? TerrainPass.TRANSLUCENT : TerrainPass.SOLID;
      RenderPassDescriptor descriptor = TerrainDraw.descriptor(first, main.getColorTextureView(), main.getDepthTextureView());
      if (descriptor == null) {
         if (!refusalSaid) {
            refusalSaid = true;
            Velorium.logger()
               .warn(
                  "Velorium drew no {} terrain into the shadow map because the pack names no pass for it, and on Minecraft 26.2 the only other pass is the game's own picture",
                  group
               );
         }
      } else {
         RenderPass pass = GeometryHold.open(RenderSystem.getDevice().createCommandEncoder(), descriptor);

         try {
            renderer.drawChunkLayer(group, matrices, camera.x, camera.y, camera.z, sampler);
         } catch (Throwable var12) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var11) {
                  var12.addSuppressed(var11);
               }
            }

            throw var12;
         }

         if (pass != null) {
            pass.close();
         }
      }
   }
}
