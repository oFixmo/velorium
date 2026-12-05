package dev.velorium.render.pbr;

import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.pack.option.EngineDefines;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

public final class PbrAtlases {
   private static final Identifier FORMAT = Identifier.withDefaultNamespace("optifine/texture.properties");
   private static final Map<Identifier, PbrAtlas> ATLASES = new HashMap<>();
   private static final String LAB_PBR = "lab-pbr";
   private static EngineDefines.TextureFormat format;

   private PbrAtlases() {
   }

   public static void stitched(Identifier atlas, GpuTexture texture, Collection<TextureAtlasSprite> sprites) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null) {
         ResourceManager resources = minecraft.getResourceManager();
         EngineDefines.TextureFormat declared = format(resources);
         if (!Objects.equals(declared, format)) {
            format = declared;
         }

         PbrAtlas previous = ATLASES.remove(atlas);
         if (previous != null) {
            previous.close();
         }

         try {
            PbrAtlas read = PbrAtlas.read(atlas, texture, sprites, resources, labPbr());
            if (read != null) {
               ATLASES.put(atlas, read);
            }
         } catch (GpuDeviceLossException var8) {
            throw var8;
         } catch (RuntimeException var9) {
            Velorium.logger().error("The material maps of {} could not be built, so its sprites keep the flat values", atlas, var9);
         }
      }
   }

   public static GpuTextureView view(GpuTextureView atlas, PbrMap map) {
      if (atlas == null) {
         return null;
      } else {
         for (PbrAtlas built : ATLASES.values()) {
            if (built.follows(atlas)) {
               return built.view(map);
            }
         }

         return null;
      }
   }

   public static boolean supplies(PbrMap map) {
      for (PbrAtlas built : ATLASES.values()) {
         if (built.view(map) != null) {
            return true;
         }
      }

      return false;
   }

   public static boolean labPbr() {
      return format != null;
   }

   public static EngineDefines.TextureFormat format() {
      return format;
   }

   public static void close() {
      ATLASES.values().forEach(PbrAtlas::close);
      ATLASES.clear();
   }

   static EngineDefines.TextureFormat format(ResourceManager resources) {
      Optional<Resource> resource = resources.getResource(FORMAT);
      if (resource.isEmpty()) {
         return null;
      } else {
         Properties properties = new Properties();

         try (InputStream stream = resource.get().open()) {
            properties.load(stream);
         } catch (Exception var8) {
            Velorium.logger().warn("{} could not be read, so the material maps are reduced and filtered as if it named no format", FORMAT, var8);
            return null;
         }

         String declared = properties.getProperty("format", "").trim();
         int slash = declared.indexOf(47);
         return !"lab-pbr".equals(slash < 0 ? declared : declared.substring(0, slash))
            ? null
            : new EngineDefines.TextureFormat("lab-pbr", version(declared, slash));
      }
   }

   private static String version(String declared, int slash) {
      if (slash < 0) {
         return null;
      } else {
         int next = declared.indexOf(47, slash + 1);
         String version = declared.substring(slash + 1, next < 0 ? declared.length() : next);
         return version.isEmpty() ? null : version;
      }
   }
}
