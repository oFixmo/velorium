package dev.velorium.render;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.mixin.access.TextureManagerAccessor;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

final class GameImages {
   private GameImages() {
   }

   static String name(GpuTextureView view) {
      if (view == null) {
         return "one white pixel, this pass having no image of its own";
      } else {
         String size = view.getWidth(0) + "x" + view.getHeight(0);
         Minecraft minecraft = Minecraft.getInstance();
         TextureManager manager = minecraft == null ? null : minecraft.getTextureManager();
         if (manager == null) {
            return "an unnamed " + size + " image";
         } else {
            Map<Identifier, AbstractTexture> loaded = ((TextureManagerAccessor)manager).velorium$byPath();

            for (Entry<Identifier, AbstractTexture> entry : loaded.entrySet()) {
               if (view.equals(viewOf(entry.getValue()))) {
                  return entry.getKey() + ", " + size;
               }
            }

            return "an image the game does not hold, " + size;
         }
      }
   }

   static GpuTextureView held(Identifier location) {
      Minecraft minecraft = Minecraft.getInstance();
      TextureManager manager = minecraft == null ? null : minecraft.getTextureManager();
      if (manager != null && location != null) {
         Map<Identifier, AbstractTexture> loaded = ((TextureManagerAccessor)manager).velorium$byPath();
         AbstractTexture texture = loaded.get(location);
         GpuTextureView view = texture == null ? null : viewOf(texture);
         if (view != null) {
            return view;
         } else {
            AbstractTexture missing = loaded.get(MissingTextureAtlasSprite.getLocation());
            return missing == null ? null : viewOf(missing);
         }
      } else {
         return null;
      }
   }

   private static GpuTextureView viewOf(AbstractTexture texture) {
      try {
         return texture.getTextureView();
      } catch (IllegalStateException var2) {
         return null;
      }
   }
}
