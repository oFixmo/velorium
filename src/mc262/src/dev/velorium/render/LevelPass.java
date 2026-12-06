package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPass.Draw;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.velorium.PolydiumBeside;
import dev.velorium.mixin.access.RenderPassAccessor;
import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;

// 26.2 form: the pass type is a concrete class here, not an interface, so
// this wrapper extends it and forwards everything to the delegate; the
// superclass state is initialised from the first delegate and never used.
public final class LevelPass extends RenderPass {
   @Nullable
   private static LevelPass current;
   @Nullable
   private final LevelPass under;
   private final GpuTextureView colour;
   @Nullable
   private final GpuTextureView depth;
   private final Supplier<RenderPass> opener;
   private final List<Supplier<String>> groups = new ArrayList<>();
   @Nullable
   private RenderPass real;
   @Nullable
   private int[] scissor;
   private boolean closed;

   private LevelPass(@Nullable LevelPass under, RenderPass first, GpuTextureView colour, @Nullable GpuTextureView depth, Supplier<RenderPass> opener) {
      super(
         ((RenderPassAccessor)first).velorium$backend(),
         ((RenderPassAccessor)first).velorium$device(),
         ((RenderPassAccessor)first).velorium$colorAttachments(),
         ((RenderPassAccessor)first).velorium$onFinish(),
         ((RenderPassAccessor)first).velorium$renderArea()
      );
      this.under = under;
      this.real = first;
      this.colour = colour;
      this.depth = depth;
      this.opener = opener;
   }

   public static RenderPass open(RenderPass first, GpuTextureView colour, @Nullable GpuTextureView depth, Supplier<RenderPass> opener) {
      LevelPass pass = new LevelPass(current, first, colour, depth, opener);
      current = pass;
      return pass;
   }

   public GpuTextureView colour() {
      return this.colour;
   }

   @Nullable
   public GpuTextureView depth() {
      return this.depth;
   }

   public static void suspendCurrent() {
      LevelPass pass = current;
      if (pass != null) {
         pass.suspend();
      }
   }

   // 26.2 overlay: the weather renderer receives no handed pass on this
   // version, so its mixin reads the views of the pass currently held.
   @Nullable
   public static LevelPass currentPass() {
      return current;
   }

   public static boolean holding() {
      LevelPass pass = current;
      return pass != null && pass.real != null;
   }

   private void suspend() {
      RenderPass open = this.real;
      if (open != null) {
         this.real = null;

         for (int i = 0; i < this.groups.size(); i++) {
            open.popDebugGroup();
         }

         open.close();
      }
   }

   private RenderPass real() {
      RenderPass open = this.real;
      if (open != null) {
         return open;
      } else if (this.closed && !PolydiumBeside.installed()) {
         throw new IllegalStateException("The level's pass is used after the level closed it");
      } else {
         // Reaching here with closed set means Polydium is installed and
         // its deferred sky (SkyFarPlane) is replaying SkyRenderer.render
         // into this pass after the level closed it. Resurrect the pass
         // on the same attachments instead of crashing the frame
         // (FLAWLOG 42). Without Polydium the throw above stands.
         this.closed = false;
         open = this.opener.get();
         this.real = open;
         RenderSystem.bindDefaultUniforms(open);

         for (Supplier<String> group : this.groups) {
            open.pushDebugGroup(group);
         }

         if (this.scissor != null) {
            open.enableScissor(this.scissor[0], this.scissor[1], this.scissor[2], this.scissor[3]);
         }

         return open;
      }
   }

   public void pushDebugGroup(Supplier<String> label) {
      this.groups.add(label);
      if (this.real != null) {
         this.real.pushDebugGroup(label);
      }
   }

   public void popDebugGroup() {
      if (!this.groups.isEmpty()) {
         this.groups.removeLast();
      }

      if (this.real != null) {
         this.real.popDebugGroup();
      }
   }

   public void writeTimestamp(GpuQueryPool pool, int index) {
      this.real().writeTimestamp(pool, index);
   }

   @Override
   public void setPipeline(RenderPipeline pipeline) {
      this.real().setPipeline(pipeline);
   }

   @Override
   public void bindTexture(String name, GpuTextureView view, GpuSampler sampler) {
      this.real().bindTexture(name, view, sampler);
   }

   public void setUniform(String name, GpuBuffer buffer) {
      this.real().setUniform(name, buffer);
   }

   public void setUniform(String name, GpuBufferSlice slice) {
      this.real().setUniform(name, slice);
   }

   public void enableScissor(int x, int y, int width, int height) {
      this.scissor = new int[]{x, y, width, height};
      this.real().enableScissor(x, y, width, height);
   }

   public void disableScissor() {
      this.scissor = null;
      if (this.real != null) {
         this.real.disableScissor();
      }
   }

   public void setVertexBuffer(int slot, GpuBufferSlice slice) {
      this.real().setVertexBuffer(slot, slice);
   }

   public void setIndexBuffer(GpuBuffer buffer, IndexType type) {
      this.real().setIndexBuffer(buffer, type);
   }

   public void drawIndexed(int baseVertex, int firstIndex, int indexCount, int instanceCount, int firstInstance) {
      this.real().drawIndexed(baseVertex, firstIndex, indexCount, instanceCount, firstInstance);
   }

   public void multiDrawIndexed(IntBuffer baseVertices, int firstIndex, int indexCount, int drawCount) {
      this.real().multiDrawIndexed(baseVertices, firstIndex, indexCount, drawCount);
   }

   public void multiDrawIndexed(PointerBuffer indices, IntBuffer counts, IntBuffer baseVertices, int drawCount) {
      this.real().multiDrawIndexed(indices, counts, baseVertices, drawCount);
   }

   public void drawIndexedIndirect(GpuBufferSlice commands, int drawCount) {
      this.real().drawIndexedIndirect(commands, drawCount);
   }

   public <T> void drawMultipleIndexed(Collection<Draw<T>> draws, GpuBuffer indices, IndexType type, Collection<String> uniformNames, T user) {
      this.real().drawMultipleIndexed(draws, indices, type, uniformNames, user);
   }

   public void draw(int firstVertex, int vertexCount, int firstInstance, int instanceCount) {
      this.real().draw(firstVertex, vertexCount, firstInstance, instanceCount);
   }

   public void multiDraw(IntBuffer firstVertices, int vertexCount, int instanceCount, int drawCount) {
      this.real().multiDraw(firstVertices, vertexCount, instanceCount, drawCount);
   }

   public void multiDraw(IntBuffer firstVertices, IntBuffer vertexCounts, int drawCount) {
      this.real().multiDraw(firstVertices, vertexCounts, drawCount);
   }

   public void drawIndirect(GpuBufferSlice commands, int drawCount) {
      this.real().drawIndirect(commands, drawCount);
   }

   public void close() {
      this.suspend();
      this.closed = true;
      if (current == this) {
         LevelPass next = this.under;

         while (next != null && next.closed) {
            next = next.under;
         }

         current = next;
      }
   }

}
