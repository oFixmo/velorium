package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.util.Mth;

final class TargetSurface implements AutoCloseable {
   private static final int USAGE = 15;
   private final String label;
   private final GpuFormat format;
   private final boolean mipped;
   private final boolean storage;
   private GpuTexture texture;
   private GpuTextureView view;
   private GpuTextureView baseView;
   private int width;
   private int height;
   private boolean chainWritten;

   TargetSurface(String label, GpuFormat format, boolean mipped, int width, int height) {
      this(label, format, mipped, false, width, height);
   }

   TargetSurface(String label, GpuFormat format, boolean mipped, boolean storage, int width, int height) {
      this.label = label;
      this.format = format;
      this.mipped = mipped;
      this.storage = storage;
      this.allocate(width, height);
   }

   static int levelsFor(boolean mipped, int width, int height) {
      return mipped ? Mth.log2(Math.max(width, height)) + 1 : 1;
   }

   int width() {
      return this.width;
   }

   int height() {
      return this.height;
   }

   boolean mipped() {
      return this.mipped;
   }

   int levels() {
      return this.texture == null ? 0 : this.texture.getMipLevels();
   }

   GpuTexture texture() {
      return this.texture;
   }

   boolean chainWritten() {
      return this.chainWritten;
   }

   void chainWritten(boolean written) {
      this.chainWritten = written;
   }

   long baseBytes() {
      return (long)this.width * this.height * this.format.blockSize();
   }

   long bytes() {
      long texels = 0L;

      for (int level = 0; level < this.levels(); level++) {
         texels += (long)Math.max(1, this.width >> level) * Math.max(1, this.height >> level);
      }

      return texels * this.format.blockSize();
   }

   GpuTextureView view() {
      return this.view;
   }

   GpuTextureView storageView() {
      return this.baseView == null ? this.view : this.baseView;
   }

   boolean storage() {
      return this.storage;
   }

   boolean resize(int width, int height) {
      if (this.texture != null && this.width == width && this.height == height) {
         return false;
      } else {
         this.close();
         this.allocate(width, height);
         return true;
      }
   }

   private void allocate(int width, int height) {
      GpuDevice device = RenderSystem.getDevice();
      int levels = levelsFor(this.mipped, width, height);
      this.width = width;
      this.height = height;
      this.chainWritten = false;

      try {
         TextureUsage.requestStorage(this.storage);

         try {
            this.texture = device.createTexture(this.label, 15, this.format, width, height, 1, levels);
         } finally {
            TextureUsage.requestStorage(false);
         }

         this.view = device.createTextureView(this.texture);
         if (levels > 1) {
            this.baseView = device.createTextureView(this.texture, 0, 1);
         }
      } catch (RuntimeException var9) {
         this.close();
         throw var9;
      }
   }

   @Override
   public void close() {
      if (this.baseView != null) {
         this.baseView.close();
         this.baseView = null;
      }

      if (this.view != null) {
         this.view.close();
         this.view = null;
      }

      if (this.texture != null) {
         this.texture.close();
         this.texture = null;
      }
   }
}
