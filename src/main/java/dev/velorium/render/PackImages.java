package dev.velorium.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.GpuFormat;
import dev.velorium.pack.model.PackTexture;
import dev.velorium.pack.model.PixelType;
import dev.velorium.pack.model.TextureStage;
import dev.velorium.pack.source.ShaderPackSource;
import dev.velorium.pack.source.ShaderProperties;
import dev.velorium.pack.target.SamplerPlan;
import dev.velorium.pack.texture.PackTextures;
import dev.velorium.pack.texture.RawImage;
import dev.velorium.pack.texture.VolumeAtlas;
import dev.velorium.uniform.NoiseTexture;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

final class PackImages {
   private static final long LOUD_BYTES = 33554432L;
   private static final int MAX_RESOURCE_BYTES = 8388608;
   private final PackTextures declared;
   private final List<PackImages.Image> images;
   private final Map<PackTexture, PackImages.Image> byTexture;
   private final Map<String, PackImages.Image> volumes;
   private final List<String> notes;

   private PackImages(
      PackTextures declared,
      List<PackImages.Image> images,
      Map<PackTexture, PackImages.Image> byTexture,
      Map<String, PackImages.Image> volumes,
      List<String> notes
   ) {
      this.declared = declared;
      this.images = List.copyOf(images);
      this.byTexture = Map.copyOf(byTexture);
      this.volumes = Map.copyOf(volumes);
      this.notes = List.copyOf(notes);
   }

   static PackImages none() {
      return new PackImages(PackTextures.empty(), List.of(), Map.of(), Map.of(), List.of());
   }

   static PackImages read(ShaderProperties properties, Map<String, String> defines, ShaderPackSource source) throws IOException {
      PackTextures declared = PackTextures.read(properties, defines, source);
      Map<String, VolumeAtlas> flat = declared.volumes();
      List<PackImages.Image> images = new ArrayList<>();
      Map<PackTexture, PackImages.Image> byTexture = new LinkedHashMap<>();
      Map<String, PackImages.Image> volumes = new LinkedHashMap<>();
      List<String> notes = new ArrayList<>(declared.notes());
      declared.refused().forEach(refused -> notes.add("Dropped " + refused));

      for (PackTexture texture : declared.supplied()) {
         VolumeAtlas atlas = texture.raw().filter(VolumeAtlas::serves).isPresent() ? flat.get(texture.sampler()) : null;
         PackImages.Image already = atlas == null ? null : volumes.get(texture.sampler());
         if (already != null) {
            if (!already.texture().path().equals(texture.path()) || !already.texture().raw().equals(texture.raw())) {
               notes.add(
                  texture.path()
                     + " is a second volume under the name "
                     + texture.sampler()
                     + ", and the shaders read "
                     + already.shape()
                     + " of "
                     + already.texture().path()
               );
            }

            byTexture.put(texture, already);
         } else {
            PackImages.Image image = decode(texture, atlas, source, notes);
            if (image != null) {
               images.add(image);
               byTexture.put(texture, image);
               if (atlas != null) {
                  volumes.put(texture.sampler(), image);
               }
            }
         }
      }

      return new PackImages(declared, images, byTexture, volumes, notes);
   }

   private static PackImages.Image decode(PackTexture texture, VolumeAtlas atlas, ShaderPackSource source, List<String> notes) {
      if (texture.gameResource()) {
         return gameResource(texture, notes);
      } else {
         Optional<Path> file = source.file(texture.path());
         if (file.isEmpty()) {
            notes.add(texture.path() + " is no longer in the pack, so " + texture.sampler() + " reads one black pixel");
            return null;
         } else {
            try {
               if (atlas != null) {
                  PackTexture.Raw raw = texture.raw().orElseThrow();
                  return new PackImages.Image(
                     texture,
                     atlas.atlasWidth(),
                     atlas.atlasHeight(),
                     atlas.spread(source.head(file.get(), raw.bytes())),
                     format(atlas.type()),
                     raw.sizeX() + "x" + raw.sizeY() + "x" + raw.sizeZ() + " laid out flat as " + atlas.atlasWidth() + "x" + atlas.atlasHeight()
                  );
               } else {
                  PackTexture.Raw plain = texture.raw().filter(RawImage::serves).orElse(null);
                  if (plain != null) {
                     RawImage image = RawImage.of(plain);
                     return new PackImages.Image(
                        texture,
                        image.width(),
                        image.height(),
                        image.widen(source.head(file.get(), plain.bytes())),
                        format(image.type()),
                        image.width() + "x" + image.height()
                     );
                  } else if (!texture.png()) {
                     PackTexture.Raw refused = texture.raw().orElseThrow();
                     notes.add(
                        texture.path()
                           + " is a raw "
                           + refused.shape()
                           + " of "
                           + refused.pixelFormat()
                           + " "
                           + refused.pixelType()
                           + ", which this engine does not lay out, so "
                           + texture.sampler()
                           + " reads one black pixel"
                     );
                     return null;
                  } else {
                     NoiseTexture.Image decoded = NoiseTexture.decode(source.bytes(file.get()));
                     return new PackImages.Image(
                        texture, decoded.width(), decoded.height(), decoded.rgba(), GpuFormat.RGBA8_UNORM, decoded.width() + "x" + decoded.height()
                     );
                  }
               }
            } catch (NoiseTexture.TooLarge var7) {
               notes.add(texture.path() + " is refused, " + var7.getMessage() + ", so " + texture.sampler() + " reads one black pixel");
               return null;
            } catch (RuntimeException | IOException var8) {
               notes.add(texture.path() + " could not be read: " + var8.getMessage() + ", so " + texture.sampler() + " reads one black pixel");
               return null;
            }
         }
      }
   }

   private static PackImages.Image gameResource(PackTexture texture, List<String> notes) {
      String path = texture.path();
      Identifier location = location(path);
      Minecraft client = Minecraft.getInstance();
      if (location != null && client != null) {
         Optional<Resource> resource = client.getResourceManager().getResource(location);
         if (resource.isEmpty()) {
            notes.add(
               path
                  + " is no file any loaded resource pack ships, so "
                  + texture.sampler()
                  + " reads the texture the game holds under that name as each draw binds it, which is how an atlas is served, and the game's missing texture while it holds none"
            );
            return new PackImages.Image(texture, 0, 0, new byte[0], GpuFormat.RGBA8_UNORM, "the game's own texture, looked up at every bind", true);
         } else {
            try {
               PackImages.Image var9;
               try (InputStream stream = resource.get().open()) {
                  byte[] bytes = stream.readNBytes(8388609);
                  if (bytes.length > 8388608) {
                     return missing(texture, notes, path + " holds more than the 8388608 bytes a texture is read under");
                  }

                  NoiseTexture.Image decoded = NoiseTexture.decode(bytes);
                  var9 = new PackImages.Image(
                     texture, decoded.width(), decoded.height(), decoded.rgba(), GpuFormat.RGBA8_UNORM, decoded.width() + "x" + decoded.height()
                  );
               }

               return var9;
            } catch (RuntimeException | IOException var12) {
               return missing(texture, notes, path + " could not be read: " + var12.getMessage());
            }
         }
      } else {
         notes.add(path + " is not a resource this client can be asked for, so " + texture.sampler() + " reads one black pixel");
         return null;
      }
   }

   static Identifier location(String path) {
      String[] parts = path.split(":", 0);
      return parts.length < 2 ? null : Identifier.tryBuild(parts[0], parts[1]);
   }

   private static PackImages.Image missing(PackTexture texture, List<String> notes, String reason) {
      notes.add(reason + ", so " + texture.sampler() + " reads the game's missing texture");
      NativeImage image = MissingTextureAtlasSprite.generateMissingImage();

      PackImages.Image var9;
      try {
         int[] texels = image.getPixelsABGR();
         byte[] rgba = new byte[texels.length * 4];

         for (int at = 0; at < texels.length; at++) {
            rgba[at * 4] = (byte)texels[at];
            rgba[at * 4 + 1] = (byte)(texels[at] >> 8);
            rgba[at * 4 + 2] = (byte)(texels[at] >> 16);
            rgba[at * 4 + 3] = (byte)(texels[at] >>> 24);
         }

         var9 = new PackImages.Image(
            texture, image.getWidth(), image.getHeight(), rgba, GpuFormat.RGBA8_UNORM, image.getWidth() + "x" + image.getHeight() + " missing texture"
         );
      } catch (Throwable var8) {
         if (image != null) {
            try {
               image.close();
            } catch (Throwable var7) {
               var8.addSuppressed(var7);
            }
         }

         throw var8;
      }

      if (image != null) {
         image.close();
      }

      return var9;
   }

   List<PackImages.Image> images() {
      return this.images;
   }

   PackImages.Image find(TextureStage stage, String sampler) {
      String name = SamplerPlan.behind(sampler);
      if (!name.equals(sampler)) {
         return this.volumes.get(name);
      } else {
         return stage == null ? null : this.declared.resolve(stage, name).map(this.byTexture::get).orElse(null);
      }
   }

   List<String> notes() {
      return this.notes;
   }

   static String describe(PackImages.Image image) {
      PackTexture texture = image.texture();
      boolean flat = texture.raw().filter(raw -> raw.shape() == PackTexture.Shape.TEXTURE_3D).isPresent();
      return texture.stage().map(stage -> stage.name().toLowerCase(Locale.ROOT)).orElse("every stage")
         + " "
         + texture.sampler()
         + " reads "
         + texture.path()
         + ", "
         + image.shape()
         + ", "
         + (texture.blur() ? "linear" : "nearest")
         + " and "
         + (texture.clamp() ? "clamped" : "repeating")
         + (flat ? ", the " + (texture.clamp() ? "clamp" : "repeat") + " done by the shader" : "");
   }

   private static GpuFormat format(PixelType type) {
      return switch (type) {
         case UNSIGNED_BYTE -> GpuFormat.RGBA8_UNORM;
         case UNSIGNED_SHORT -> GpuFormat.RGBA16_UNORM;
         case HALF_FLOAT -> GpuFormat.RGBA16_FLOAT;
         case FLOAT -> GpuFormat.RGBA32_FLOAT;
         default -> throw new IllegalStateException(type + " is not a type a blob goes up in");
      };
   }

   long bytes() {
      long total = 0L;

      for (PackImages.Image image : this.images) {
         total += image.bytes();
      }

      return total;
   }

   boolean loud() {
      return this.bytes() > 33554432L;
   }

   record Image(PackTexture texture, int width, int height, byte[] pixels, GpuFormat format, String shape, boolean live) {
      Image(PackTexture texture, int width, int height, byte[] pixels, GpuFormat format, String shape) {
         this(texture, width, height, pixels, format, shape, false);
      }

      long bytes() {
         return this.pixels.length;
      }
   }
}
