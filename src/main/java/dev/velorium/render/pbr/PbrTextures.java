package dev.velorium.render.pbr;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.util.UncheckedAutoCloseable;
import dev.velorium.Velorium;
import dev.velorium.mixin.access.TextureManagerAccessor;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

public final class PbrTextures {
   private static final int USAGE = 5;
   private static final Map<Identifier, PbrTextures.Maps> BY_NAME = new HashMap<>();
   private static final Map<GpuTexture, PbrTextures.Maps> BY_TEXTURE = new WeakHashMap<>();
   private static final Set<GpuTexture> WANTED = Collections.newSetFromMap(new IdentityHashMap<>());
   private static final PbrTextures.Maps NOTHING = new PbrTextures.Maps();

   private PbrTextures() {
   }

   public static GpuTextureView view(GpuTextureView bound, PbrMap map) {
      if (bound == null) {
         return null;
      } else {
         PbrTextures.Maps built = BY_TEXTURE.get(bound.texture());
         if (built == null) {
            WANTED.add(bound.texture());
            return null;
         } else {
            return built.views.get(map);
         }
      }
   }

   public static void load() {
      if (!WANTED.isEmpty()) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft == null) {
            WANTED.clear();
         } else {
            Map<Identifier, AbstractTexture> loaded = ((TextureManagerAccessor)minecraft.getTextureManager()).velorium$byPath();
            ResourceManager resources = minecraft.getResourceManager();

            for (GpuTexture wanted : WANTED) {
               BY_TEXTURE.put(wanted, read(wanted, loaded, resources));
            }

            WANTED.clear();
         }
      }
   }

   public static void close() {
      BY_NAME.values().forEach(PbrTextures.Maps::close);
      BY_NAME.clear();
      BY_TEXTURE.clear();
      WANTED.clear();
   }

   private static PbrTextures.Maps read(GpuTexture wanted, Map<Identifier, AbstractTexture> loaded, ResourceManager resources) {
      Identifier name = named(wanted, loaded);
      if (name == null) {
         return NOTHING;
      } else {
         PbrTextures.Maps replaced = BY_NAME.remove(name);
         if (replaced != null) {
            replaced.close();
         }

         PbrTextures.Maps built = new PbrTextures.Maps();

         try {
            for (PbrMap map : PbrMap.values()) {
               read(built, map, beside(name, map), resources);
            }
         } catch (GpuDeviceLossException var10) {
            throw var10;
         } catch (RuntimeException var11) {
            built.close();
            Velorium.logger().error("The material maps of {} could not be built, so it keeps the flat values", name, var11);
            return NOTHING;
         }

         if (built.views.isEmpty()) {
            return NOTHING;
         } else {
            BY_NAME.put(name, built);
            Velorium.logger().info("The resource pack answers {} for {}", built.answered(), name);
            return built;
         }
      }
   }

   private static Identifier named(GpuTexture wanted, Map<Identifier, AbstractTexture> loaded) {
      for (AbstractTexture texture : loaded.values()) {
         if (texture instanceof SimpleTexture simple && holds(simple, wanted)) {
            return simple.resourceId();
         }
      }

      return null;
   }

   private static boolean holds(AbstractTexture texture, GpuTexture wanted) {
      try {
         return texture.getTexture() == wanted;
      } catch (IllegalStateException var3) {
         return false;
      }
   }

   private static Identifier beside(Identifier texture, PbrMap map) {
      String path = texture.getPath();
      int dot = path.lastIndexOf(46);
      String suffixed = dot > path.lastIndexOf(47) ? path.substring(0, dot) + map.suffix() + path.substring(dot) : path + map.suffix();
      return Identifier.fromNamespaceAndPath(texture.getNamespace(), suffixed);
   }

   private static void read(PbrTextures.Maps into, PbrMap map, Identifier location, ResourceManager resources) {
      Optional<Resource> resource = resources.getResource(location);
      if (!resource.isEmpty()) {
         NativeImage image;
         try (InputStream stream = resource.get().open()) {
            image = NativeImage.read(stream);
         } catch (RuntimeException | IOException var17) {
            Velorium.logger().warn("{} could not be read, so its texture keeps the flat {} value", new Object[]{location, map.sampler(), var17});
            return;
         }

         try {
            GpuDevice device = RenderSystem.getDevice();
            GpuTexture texture = device.createTexture(location::toString, 5, GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, 1);
            into.textures.put(map, texture);
            into.views.put(map, device.createTextureView(texture));
            device.createCommandEncoder().writeToTexture(texture, image);
         } finally {
            image.close();
         }
      }
   }

   private static final class Maps {
      private final Map<PbrMap, GpuTexture> textures = new EnumMap<>(PbrMap.class);
      private final Map<PbrMap, GpuTextureView> views = new EnumMap<>(PbrMap.class);

      String answered() {
         return this.views.keySet().stream().map(PbrMap::sampler).collect(Collectors.joining(" and "));
      }

      void close() {
         this.views.values().forEach(UncheckedAutoCloseable::close);
         this.views.clear();
         this.textures.values().forEach(UncheckedAutoCloseable::close);
         this.textures.clear();
      }
   }
}
