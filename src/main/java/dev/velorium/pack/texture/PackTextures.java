package dev.velorium.pack.texture;

import dev.velorium.pack.model.PackTexture;
import dev.velorium.pack.model.PixelFormat;
import dev.velorium.pack.model.PixelType;
import dev.velorium.pack.model.TargetFormat;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.model.TextureStage;
import dev.velorium.pack.source.ShaderPackSource;
import dev.velorium.pack.source.ShaderProperties;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.Map.Entry;

public final class PackTextures {
   private static final String CUSTOM_PREFIX = "customTexture.";
   private static final String STAGE_PREFIX = "texture.";
   private static final int PNG_TOKENS = 1;
   private static final int RAW_1D_TOKENS = 6;
   private static final int RAW_2D_TOKENS = 7;
   private static final int RAW_3D_TOKENS = 8;
   private static final long PNG_SIGNATURE = -8552249625308161526L;
   private static final int IHDR_LENGTH = 13;
   private static final int IHDR_TYPE = 1229472850;
   private static final int PNG_HEADER_BYTES = 16;
   private final List<PackTexture> supplied;
   private final List<PackTextures.Refused> refused;
   private final List<String> notes;
   private final Map<TextureStage, Map<String, PackTexture>> overrides;
   private final Map<TextureStage, Set<String>> diverted;
   private final Set<String> divertedEverywhere;
   private final Map<String, PackTexture> named;

   private PackTextures(List<PackTexture> supplied, List<PackTextures.Refused> refused, List<String> notes) {
      this.supplied = List.copyOf(supplied);
      this.refused = List.copyOf(refused);
      this.notes = List.copyOf(notes);
      Map<TextureStage, Map<String, PackTexture>> overrides = new EnumMap<>(TextureStage.class);
      Map<String, PackTexture> named = new LinkedHashMap<>();

      for (PackTexture texture : supplied) {
         texture.stage()
            .ifPresentOrElse(
               stage -> overrides.computeIfAbsent(stage, var0x -> new LinkedHashMap<>()).put(texture.sampler(), texture),
               () -> named.put(texture.sampler(), texture)
            );
      }

      Map<TextureStage, Set<String>> diverted = new EnumMap<>(TextureStage.class);
      Set<String> divertedEverywhere = new LinkedHashSet<>();

      for (PackTextures.Refused one : refused) {
         if (!one.sampler().isEmpty()) {
            one.stage()
               .ifPresentOrElse(
                  stage -> diverted.computeIfAbsent(stage, var0x -> new LinkedHashSet<>()).add(one.sampler()), () -> divertedEverywhere.add(one.sampler())
               );
         }
      }

      this.overrides = Map.copyOf(overrides);
      this.diverted = Map.copyOf(diverted);
      this.divertedEverywhere = Set.copyOf(divertedEverywhere);
      this.named = Map.copyOf(named);
   }

   public static PackTextures empty() {
      return new PackTextures(List.of(), List.of(), List.of());
   }

   public static PackTextures read(ShaderProperties properties, Map<String, String> defines, ShaderPackSource source) throws IOException {
      List<PackTexture> supplied = new ArrayList<>();
      List<PackTextures.Refused> refused = new ArrayList<>();
      List<String> notes = new ArrayList<>();

      for (Entry<String, String> line : properties.customTextures(defines).entrySet()) {
         read(line.getKey(), line.getValue(), defines, source, supplied, refused, notes);
      }

      return new PackTextures(supplied, refused, notes);
   }

   private static void read(
      String key,
      String value,
      Map<String, String> defines,
      ShaderPackSource source,
      List<PackTexture> supplied,
      List<PackTextures.Refused> refused,
      List<String> notes
   ) throws IOException {
      Optional<TextureStage> stage;
      String sampler;
      if (key.startsWith("customTexture.")) {
         stage = Optional.empty();
         sampler = key.substring("customTexture.".length());
      } else {
         String rest = key.substring("texture.".length());
         int dot = rest.indexOf(46);
         if (dot < 0) {
            refused.add(PackTextures.Refused.of(key, value, "names no stage to override the sampler in"));
            return;
         }

         stage = TextureStage.parse(rest.substring(0, dot));
         if (stage.isEmpty()) {
            refused.add(PackTextures.Refused.of(key, value, "names the stage " + rest.substring(0, dot) + ", which is not one of the seven"));
            return;
         }

         String tail = rest.substring(dot + 1);
         int inner = tail.indexOf(46);
         sampler = inner < 0 ? tail : tail.substring(0, inner);
      }

      if (sampler.isEmpty()) {
         refused.add(PackTextures.Refused.of(key, value, "names no sampler"));
      } else {
         String[] parts = value.trim().split(" ", -1);
         if (parts.length == 1 || parts.length >= 6 && parts.length <= 8) {
            String path = parts[0];
            if (PackTexture.gameResource(path)) {
               supplied.add(new PackTexture(sampler, stage, path, Optional.empty(), false, false));
            } else {
               Optional<PackTexture.Raw> raw = parts.length == 1 ? Optional.empty() : rawOf(parts, defines);
               if (parts.length != 1 && raw.isEmpty()) {
                  refused.add(new PackTextures.Refused(key, value, "declares a raw texture this cannot read", stage, sampler));
               } else {
                  Optional<Path> file = source.file(path);
                  if (file.isEmpty()) {
                     refused.add(
                        source.insidePack(path)
                           ? PackTextures.Refused.of(
                              key, value, "points at " + path + ", which the pack does not ship, so " + sampler + " reads what it read before"
                           )
                           : new PackTextures.Refused(key, value, "points at " + path + ", which is outside the pack", stage, sampler)
                     );
                  } else {
                     long size = source.size(file.get());
                     if (raw.isPresent()) {
                        long wanted = raw.get().bytes();
                        if (size < wanted) {
                           refused.add(
                              new PackTextures.Refused(key, value, path + " holds " + size + " bytes and the declaration asks for " + wanted, stage, sampler)
                           );
                           return;
                        }

                        if (size > wanted) {
                           notes.add(path + " holds " + size + " bytes for a declaration of " + wanted + ", and the tail is not uploaded");
                        }
                     } else {
                        Optional<String> unreadable = pngHeader(source, file.get(), size);
                        if (unreadable.isPresent()) {
                           refused.add(
                              PackTextures.Refused.of(
                                 key, value, path + " is not a PNG the game reads (" + unreadable.get() + "), so " + sampler + " reads what it read before"
                              )
                           );
                           return;
                        }
                     }

                     String meta = meta(source, path);
                     boolean sampled = raw.isPresent();
                     PackTexture texture = new PackTexture(sampler, stage, path, raw, field(meta, "blur").orElse(sampled), field(meta, "clamp").orElse(sampled));
                     if (flattenable(texture)) {
                        VolumeAtlas atlas = VolumeAtlas.of(raw.orElseThrow(), texture.clamp());
                        if (!atlas.fits()) {
                           refused.add(
                              new PackTextures.Refused(
                                 key,
                                 value,
                                 path + " lays out flat as " + atlas.atlasWidth() + "x" + atlas.atlasHeight() + ", which is past what a texture can be",
                                 stage,
                                 sampler
                              )
                           );
                           return;
                        }
                     } else if (volume(texture)) {
                        notes.add(
                           path
                              + " is a volume of "
                              + raw.orElseThrow().pixelFormat()
                              + " "
                              + raw.orElseThrow().pixelType()
                              + ", which is not laid out flat here, so "
                              + sampler
                              + " stays a sampler3D and no program declaring it can be built"
                        );
                     } else if (raw.filter(RawImage::serves).isPresent()) {
                        RawImage image = RawImage.of(raw.orElseThrow());
                        if (!image.fits()) {
                           refused.add(
                              new PackTextures.Refused(
                                 key,
                                 value,
                                 path + " is declared " + image.width() + "x" + image.height() + ", which is past what a texture can be",
                                 stage,
                                 sampler
                              )
                           );
                           return;
                        }
                     }

                     supplied.add(texture);
                  }
               }
            }
         } else {
            refused.add(
               new PackTextures.Refused(key, value, "holds " + parts.length + " words, and the format gives a meaning to 1, 6, 7 and 8", stage, sampler)
            );
         }
      }
   }

   private static Optional<PackTexture.Raw> rawOf(String[] parts, Map<String, String> defines) {
      PackTexture.Shape shape = switch (parts.length) {
         case 6 -> PackTexture.Shape.TEXTURE_1D;
         case 7 -> flat(parts[1]);
         default -> PackTexture.Shape.TEXTURE_3D;
      };
      if (shape == null) {
         return Optional.empty();
      } else {
         int dimensions = parts.length - 6 + 1;
         int[] size = new int[]{1, 1, 1};

         try {
            for (int axis = 0; axis < dimensions; axis++) {
               String token = parts[3 + axis];

               int val;
               try {
                  val = Integer.parseInt(token);
               } catch (NumberFormatException var10) {
                  String defined = defines != null ? defines.get(token) : null;
                  if (defined != null) {
                     val = Integer.parseInt(defined.trim());
                  } else {
                     if (!"KER_TEX_SIZE".equals(token)) {
                        throw var10;
                     }

                     val = 1024;
                  }
               }

               size[axis] = val;
            }
         } catch (NumberFormatException var11) {
            return Optional.empty();
         }

         for (int axis = 0; axis < dimensions; axis++) {
            if (size[axis] <= 0) {
               return Optional.empty();
            }
         }

         Optional<PixelFormat> pixelFormat = PixelFormat.parse(parts[parts.length - 2]);
         Optional<PixelType> pixelType = PixelType.parse(parts[parts.length - 1]);
         if (!pixelFormat.isEmpty() && !pixelType.isEmpty()) {
            TargetFormat.Resolution internal = TargetFormat.resolve(parts[2]);
            return internal.reason() == TargetFormat.Reason.UNKNOWN
               ? Optional.empty()
               : Optional.of(new PackTexture.Raw(shape, internal, size[0], size[1], size[2], pixelFormat.get(), pixelType.get()));
         } else {
            return Optional.empty();
         }
      }
   }

   private static PackTexture.Shape flat(String word) {
      String name = word.trim().toUpperCase(Locale.ROOT);
      if (name.equals(PackTexture.Shape.TEXTURE_2D.name())) {
         return PackTexture.Shape.TEXTURE_2D;
      } else {
         return name.equals(PackTexture.Shape.TEXTURE_RECTANGLE.name()) ? PackTexture.Shape.TEXTURE_RECTANGLE : null;
      }
   }

   private static Optional<String> pngHeader(ShaderPackSource source, Path file, long size) {
      if (size < 16L) {
         return Optional.of("PNG header missing");
      } else {
         ByteBuffer header;
         try {
            header = ByteBuffer.wrap(source.head(file, 16L));
         } catch (IOException var6) {
            return Optional.of(var6.getMessage());
         }

         if (header.getLong(0) != -8552249625308161526L) {
            return Optional.of("bad PNG signature");
         } else if (header.getInt(8) != 13) {
            return Optional.of("bad length for the IHDR chunk");
         } else {
            return header.getInt(12) == 1229472850 ? Optional.empty() : Optional.of("bad type for the IHDR chunk");
         }
      }
   }

   private static String meta(ShaderPackSource source, String path) throws IOException {
      Optional<Path> meta = source.file(path + ".mcmeta");
      return meta.isEmpty() ? "" : String.join(" ", source.readLines(meta.get()));
   }

   private static Optional<Boolean> field(String text, String name) {
      int at = text.indexOf("\"" + name + "\"");
      if (at < 0) {
         return Optional.empty();
      } else {
         int colon = text.indexOf(58, at);
         if (colon < 0) {
            return Optional.empty();
         } else {
            String tail = text.substring(colon + 1).stripLeading();
            if (tail.startsWith("true")) {
               return Optional.of(true);
            } else {
               return tail.startsWith("false") ? Optional.of(false) : Optional.empty();
            }
         }
      }
   }

   public List<PackTexture> supplied() {
      return this.supplied;
   }

   public Map<String, VolumeAtlas> volumes() {
      Map<String, VolumeAtlas> flat = new LinkedHashMap<>();

      for (PackTexture texture : this.supplied) {
         if (flattenable(texture)) {
            flat.putIfAbsent(texture.sampler(), VolumeAtlas.of(texture.raw().orElseThrow(), texture.clamp()));
         }
      }

      return Collections.unmodifiableMap(flat);
   }

   private static boolean flattenable(PackTexture texture) {
      return texture.raw().filter(VolumeAtlas::serves).isPresent();
   }

   private static boolean volume(PackTexture texture) {
      return texture.raw().filter(raw -> raw.shape() == PackTexture.Shape.TEXTURE_3D).isPresent();
   }

   public List<PackTextures.Refused> refused() {
      return this.refused;
   }

   public List<String> notes() {
      return this.notes;
   }

   public Optional<PackTexture> resolve(TextureStage stage, String sampler) {
      Map<String, PackTexture> forStage = this.overrides.getOrDefault(stage, Map.of());

      for (String spelling : spellings(sampler)) {
         PackTexture found = forStage.get(spelling);
         if (found != null) {
            return Optional.of(found).filter(texture -> !volume(texture));
         }
      }

      return Optional.ofNullable(this.named.get(sampler)).filter(texture -> !volume(texture));
   }

   public Set<String> suppliedTo(TextureStage stage) {
      Set<String> names = new LinkedHashSet<>();
      this.named.forEach((sampler, texture) -> {
         if (!volume(texture)) {
            names.add(sampler);
         }
      });
      this.overrides.getOrDefault(stage, Map.of()).forEach((sampler, texture) -> {
         if (!volume(texture)) {
            names.addAll(spellings(sampler));
         }
      });
      this.diverted.getOrDefault(stage, Set.of()).forEach(sampler -> names.addAll(spellings(sampler)));
      this.divertedEverywhere.forEach(sampler -> names.addAll(spellings(sampler)));
      return names;
   }

   public Set<String> picturesTo(TextureStage stage) {
      Set<String> names = new LinkedHashSet<>();
      this.overrides.getOrDefault(stage, Map.of()).forEach((sampler, texture) -> {
         if (texture.raw().isEmpty()) {
            names.addAll(spellings(sampler));
         }
      });
      return names;
   }

   private static List<String> spellings(String sampler) {
      OptionalInt index = TargetName.index(sampler);
      return index.isEmpty()
         ? List.of(sampler)
         : TargetName.legacyAlias(index.getAsInt())
            .map(alias -> List.of(TargetName.canonical(index.getAsInt()), alias))
            .orElse(List.of(TargetName.canonical(index.getAsInt())));
   }

   public record Refused(String key, String value, String reason, Optional<TextureStage> stage, String sampler) {
      private static PackTextures.Refused of(String key, String value, String reason) {
         return new PackTextures.Refused(key, value, reason, Optional.empty(), "");
      }

      @Override
      public String toString() {
         return this.key + "=" + this.value + ": " + this.reason;
      }
   }
}
