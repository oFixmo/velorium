package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;

public final class GlyphIntensity {
   private static final Map<GpuTexture, GpuTextureView> VIEWS = new IdentityHashMap<>();
   private static final ThreadLocal<Boolean> SWIZZLING = ThreadLocal.withInitial(() -> false);

   private GlyphIntensity() {
   }

   static GpuTextureView view(GpuTextureView sheet) {
      release();
      GpuTexture texture = sheet.texture();
      if (!texture.isClosed() && texture.getFormat() == GpuFormat.R8_UNORM) {
         GpuTextureView held = VIEWS.get(texture);
         if (held != null) {
            return held;
         } else {
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device == null) {
               return sheet;
            } else {
               SWIZZLING.set(true);

               GpuTextureView made;
               label48: {
                  GpuTextureView var6;
                  try {
                     made = device.createTextureView(texture, sheet.baseMipLevel(), sheet.mipLevels());
                     break label48;
                  } catch (GpuDeviceLossException var11) {
                     throw var11;
                  } catch (RuntimeException var12) {
                     Velorium.logger()
                        .error(
                           "Could not build a swizzled view of the font sheet "
                              + texture.getLabel()
                              + ", so the pack reads it with one channel and draws its text red",
                           var12
                        );
                     var6 = sheet;
                  } finally {
                     SWIZZLING.set(false);
                  }

                  return var6;
               }

               VIEWS.put(texture, made);
               return made;
            }
         }
      } else {
         return sheet;
      }
   }

   public static boolean swizzling() {
      return SWIZZLING.get();
   }

   private static void release() {
      Iterator<Entry<GpuTexture, GpuTextureView>> held = VIEWS.entrySet().iterator();

      while (held.hasNext()) {
         Entry<GpuTexture, GpuTextureView> entry = held.next();
         if (entry.getKey().isClosed()) {
            entry.getValue().close();
            held.remove();
         }
      }
   }
}
