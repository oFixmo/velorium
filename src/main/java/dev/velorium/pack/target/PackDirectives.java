package dev.velorium.pack.target;

import dev.velorium.pack.model.ProgramNames;
import dev.velorium.pack.model.TargetFormat;
import dev.velorium.pack.option.SettingSet;
import dev.velorium.pack.program.ProgramSet;
import dev.velorium.pack.source.DimensionSet;
import dev.velorium.pack.source.IncludeExpander;
import dev.velorium.pack.source.ShaderPackSource;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

public final class PackDirectives {
   public static final String HIGHER_SHADOWCOLOR = "HIGHER_SHADOWCOLOR";
   public static final int MAX_SHADOW_COLOURS = 8;
   public static final int SHADOW_COLOURS = 2;
   private final float sunPathRotation;
   private final float ambientOcclusionLevel;
   private final float wetnessHalflife;
   private final float eyeBrightnessHalflife;
   private final float centerDepthHalflife;
   private final int noiseTextureResolution;
   private final int shadowMapResolution;
   private final float shadowDistance;
   private final float shadowDistanceRenderMul;
   private final boolean forcesShadowRenderDistance;
   private final float voxelDistance;
   private final float entityShadowDistanceMul;
   private final float shadowNearPlane;
   private final float shadowFarPlane;
   private final float shadowIntervalSize;
   private final Map<Integer, PackDirectives.ShadowColour> shadowColours;
   private final List<PackDirectives.ShadowDepth> shadowDepths;

   public static int shadowColours(boolean declared) {
      return declared ? 8 : 2;
   }

   private PackDirectives(PackDirectives.Builder builder) {
      this.sunPathRotation = builder.sunPathRotation;
      this.ambientOcclusionLevel = builder.ambientOcclusionLevel;
      this.wetnessHalflife = builder.wetnessHalflife;
      this.eyeBrightnessHalflife = builder.eyeBrightnessHalflife;
      this.centerDepthHalflife = builder.centerDepthHalflife;
      this.noiseTextureResolution = builder.noiseTextureResolution;
      this.shadowMapResolution = builder.shadowMapResolution;
      this.shadowDistance = builder.shadowDistance;
      this.shadowDistanceRenderMul = builder.shadowDistanceRenderMul;
      this.forcesShadowRenderDistance = builder.forcesShadowRenderDistance;
      this.voxelDistance = builder.voxelDistance;
      this.entityShadowDistanceMul = builder.entityShadowDistanceMul;
      this.shadowNearPlane = builder.shadowNearPlane;
      this.shadowFarPlane = builder.shadowFarPlane;
      this.shadowIntervalSize = builder.shadowIntervalSize;
      Map<Integer, PackDirectives.ShadowColour> colours = new TreeMap<>();
      builder.shadowColours.forEach((index, setting) -> colours.put(index, setting.build()));
      this.shadowColours = Collections.unmodifiableMap(colours);
      this.shadowDepths = List.of(
         new PackDirectives.ShadowDepth(builder.depthNearest[0], builder.depthMipmap[0]),
         new PackDirectives.ShadowDepth(builder.depthNearest[1], builder.depthMipmap[1])
      );
   }

   public static PackDirectives defaults() {
      return builder().build();
   }

   public static PackDirectives.Builder builder() {
      return new PackDirectives.Builder();
   }

   public static PackDirectives read(ShaderPackSource source, SettingSet settings, String dimension) throws IOException {
      ProgramSet programs = ProgramSet.enumerate(source, DimensionSet.discover(source));
      boolean present = !dimension.equals("") && source.topLevelDirectories().contains(dimension);
      List<ProgramSet.ProgramKey> entries = programs.fragmentsOf(present ? dimension : "");
      IncludeExpander expander = new IncludeExpander(source, settings);
      PackDirectives.Builder builder = builder();

      for (ProgramSet.ProgramKey key : ProgramSet.sorted(entries, ProgramNames::directiveRank)) {
         Optional<Path> file = source.file(key.file());
         if (!file.isEmpty()) {
            try {
               builder.accept(expander.expand(file.get()));
            } catch (RuntimeException | IOException var12) {
            }
         }
      }

      return builder.build();
   }

   public float sunPathRotation() {
      return this.sunPathRotation;
   }

   public float ambientOcclusionLevel() {
      return this.ambientOcclusionLevel;
   }

   public float wetnessHalflife() {
      return this.wetnessHalflife;
   }

   public float drynessHalflife() {
      return 200.0F;
   }

   public float eyeBrightnessHalflife() {
      return this.eyeBrightnessHalflife;
   }

   public float centerDepthHalflife() {
      return this.centerDepthHalflife;
   }

   public int noiseTextureResolution() {
      return this.noiseTextureResolution;
   }

   public int shadowMapResolution() {
      return this.shadowMapResolution;
   }

   public float shadowDistance() {
      return this.shadowDistance;
   }

   public float shadowDistanceRenderMul() {
      return this.shadowDistanceRenderMul;
   }

   public boolean forcesShadowRenderDistance() {
      return this.forcesShadowRenderDistance && this.shadowDistanceRenderMul >= 0.0F;
   }

   public float voxelDistance() {
      return this.voxelDistance;
   }

   public float entityShadowDistanceMul() {
      return this.entityShadowDistanceMul;
   }

   public float shadowNearPlane() {
      return this.shadowNearPlane;
   }

   public float shadowFarPlane() {
      return this.shadowFarPlane;
   }

   public float shadowIntervalSize() {
      return this.shadowIntervalSize;
   }

   public PackDirectives.ShadowColour shadowColour(int index) {
      PackDirectives.ShadowColour declared = this.shadowColours.get(index);
      return declared == null ? PackDirectives.Builder.SHADOW_COLOUR_DEFAULT : declared;
   }

   public boolean shadowColourMipmap(int index) {
      PackDirectives.ShadowColour colour = this.shadowColours.get(index);
      return colour != null && colour.mipmap();
   }

   public Set<Integer> shadowColoursDeclared() {
      return this.shadowColours.keySet();
   }

   public PackDirectives.ShadowDepth shadowDepth(int index) {
      return index >= 0 && index < this.shadowDepths.size() ? this.shadowDepths.get(index) : new PackDirectives.ShadowDepth(false, false);
   }

   public boolean shadowDepthNearest(int index) {
      return this.shadowDepth(index).nearest();
   }

   public boolean shadowDepthMipmap(int index) {
      return this.shadowDepth(index).mipmap();
   }

   public static final class Builder {
      private static final float DRYNESS_HALFLIFE = 200.0F;
      private static final int MAX_NOISE_RESOLUTION = 4096;
      private static final String SHADOW_COLOUR = "shadowcolor";
      private static final int SHADOW_DEPTHS = 2;
      private final boolean[] depthNearest = new boolean[2];
      private final boolean[] depthMipmap = new boolean[2];
      private static final PackDirectives.ShadowColour SHADOW_COLOUR_DEFAULT = new PackDirectives.ShadowColour(
         TargetFormat.defaultFormat(), true, new TargetDirectives.Colour(1.0F, 1.0F, 1.0F, 1.0F), false, false
      );
      private final Map<Integer, PackDirectives.Builder.ShadowSetting> shadowColours = new TreeMap<>();
      private float sunPathRotation;
      private float ambientOcclusionLevel = 1.0F;
      private float wetnessHalflife = 600.0F;
      private float eyeBrightnessHalflife = 10.0F;
      private float centerDepthHalflife = 1.0F;
      private int noiseTextureResolution = 256;
      private int shadowMapResolution = 1024;
      private float shadowDistance = 160.0F;
      private float shadowDistanceRenderMul = -1.0F;
      private boolean forcesShadowRenderDistance;
      private float voxelDistance;
      private float entityShadowDistanceMul = 1.0F;
      private float shadowNearPlane = -100.05F;
      private float shadowFarPlane = 156.0F;
      private float shadowIntervalSize = 2.0F;

      private Builder() {
      }

      public PackDirectives.Builder accept(IncludeExpander.ExpandedUnit unit) {
         for (ConstDirectives.Directive directive : ConstDirectives.read(unit)) {
            this.apply(directive);
         }

         return this;
      }

      public PackDirectives build() {
         return new PackDirectives(this);
      }

      private void apply(ConstDirectives.Directive directive) {
         String var2 = directive.name();
         switch (var2) {
            case "sunPathRotation":
               asFloat(directive, value -> this.sunPathRotation = value);
               break;
            case "ambientOcclusionLevel":
               asFloat(directive, value -> this.ambientOcclusionLevel = Math.clamp(value, 0.0F, 1.0F));
               break;
            case "wetnessHalflife":
               asFloat(directive, value -> this.wetnessHalflife = value);
               break;
            case "drynessHalflife":
               asFloat(directive, value -> this.wetnessHalflife = value);
               break;
            case "eyeBrightnessHalflife":
               asFloat(directive, value -> this.eyeBrightnessHalflife = value);
               break;
            case "centerDepthHalflife":
               asFloat(directive, value -> this.centerDepthHalflife = value);
               break;
            case "noiseTextureResolution":
               asInt(directive, value -> this.noiseTextureResolution = Math.clamp((long)value, 1, 4096));
               break;
            case "shadowMapResolution":
               asInt(directive, value -> this.shadowMapResolution = value);
               break;
            case "shadowDistance":
               asFloat(directive, value -> this.shadowDistance = value);
               break;
            case "shadowDistanceRenderMul":
               asFloat(directive, value -> {
                  this.shadowDistanceRenderMul = value;
                  this.forcesShadowRenderDistance = true;
               });
               break;
            case "voxelDistance":
               asFloat(directive, value -> this.voxelDistance = value);
               break;
            case "entityShadowDistanceMul":
               asFloat(directive, value -> this.entityShadowDistanceMul = value);
               break;
            case "shadowNearPlane":
               asFloat(directive, value -> this.shadowNearPlane = value);
               break;
            case "shadowFarPlane":
               asFloat(directive, value -> this.shadowFarPlane = value);
               break;
            case "shadowIntervalSize":
               asFloat(directive, value -> this.shadowIntervalSize = value);
               break;
            case "shadowtexNearest":
            case "shadowtex0Nearest":
            case "shadow0MinMagNearest":
               asBool(directive, value -> this.depthNearest[0] = value);
               break;
            case "shadowtex1Nearest":
            case "shadow1MinMagNearest":
               asBool(directive, value -> this.depthNearest[1] = value);
               break;
            case "generateShadowMipmap":
               asBool(directive, value -> {
                  this.depthMipmap[0] = value;
                  this.depthMipmap[1] = value;
               });
               break;
            case "shadowtexMipmap":
            case "shadowtex0Mipmap":
               asBool(directive, value -> this.depthMipmap[0] = value);
               break;
            case "shadowtex1Mipmap":
               asBool(directive, value -> this.depthMipmap[1] = value);
               break;
            case "generateShadowColorMipmap":
            case "shadowcolorMipmap":
               asBool(directive, value -> {
                  for (int i = 0; i < 8; i++) {
                     this.setting(i).mipmap = value;
                  }
               });
               break;
            default:
               this.shadowColour(directive);
         }
      }

      private void shadowColour(ConstDirectives.Directive directive) {
         String name = directive.name();
         if (name.startsWith("shadowcolor")) {
            int cursor = "shadowcolor".length();

            while (cursor < name.length() && Character.isDigit(name.charAt(cursor))) {
               cursor++;
            }

            int digits = cursor - "shadowcolor".length();
            if (digits >= 1 && digits <= 2 && cursor != name.length()) {
               int index = Integer.parseInt(name.substring("shadowcolor".length(), cursor));
               String suffix = name.substring(cursor);
               String type = directive.type();
               String value = directive.value().trim();
               switch (suffix) {
                  case "Format":
                     if (type.equals("int")) {
                        this.setting(index).format = TargetFormat.resolve(value);
                     }
                     break;
                  case "Clear":
                     if (type.equals("bool") && (value.equals("true") || value.equals("false"))) {
                        this.setting(index).clear = value.equals("true");
                     }
                     break;
                  case "ClearColor":
                     if (type.equals("vec4")) {
                        TargetDirectives.parseColour(value).ifPresent(colour -> this.setting(index).clearColour = colour);
                     }
                     break;
                  case "Mipmap":
                  case "MipmapEnabled":
                     asBool(directive, val -> this.setting(index).mipmap = val);
               }
            }
         }
      }

      private PackDirectives.Builder.ShadowSetting setting(int index) {
         return this.shadowColours.computeIfAbsent(index, var0 -> new PackDirectives.Builder.ShadowSetting());
      }

      private static void asFloat(ConstDirectives.Directive directive, PackDirectives.Builder.FloatSetter setter) {
         if (directive.type().equals("float")) {
            try {
               setter.set(Float.parseFloat(directive.value().trim().toLowerCase(Locale.ROOT)));
            } catch (NumberFormatException var3) {
            }
         }
      }

      private static void asInt(ConstDirectives.Directive directive, PackDirectives.Builder.IntSetter setter) {
         if (directive.type().equals("int")) {
            try {
               setter.set(Integer.parseInt(directive.value().trim()));
            } catch (NumberFormatException var3) {
            }
         }
      }

      private static void asBool(ConstDirectives.Directive directive, PackDirectives.Builder.BooleanSetter setter) {
         if (directive.type().equals("bool")) {
            String value = directive.value().trim();
            if (value.equals("true") || value.equals("false")) {
               setter.set(value.equals("true"));
            }
         }
      }

      @FunctionalInterface
      private interface BooleanSetter {
         void set(boolean var1);
      }

      @FunctionalInterface
      private interface FloatSetter {
         void set(float var1);
      }

      @FunctionalInterface
      private interface IntSetter {
         void set(int var1);
      }

      private static final class ShadowSetting {
         private TargetFormat.Resolution format;
         private Boolean clear;
         private TargetDirectives.Colour clearColour;
         private Boolean mipmap;

         private PackDirectives.ShadowColour build() {
            return new PackDirectives.ShadowColour(
               this.format == null ? PackDirectives.Builder.SHADOW_COLOUR_DEFAULT.format() : this.format,
               this.clear == null ? PackDirectives.Builder.SHADOW_COLOUR_DEFAULT.clear() : this.clear,
               this.clearColour == null ? PackDirectives.Builder.SHADOW_COLOUR_DEFAULT.clearColour() : this.clearColour,
               this.clearColour != null,
               this.mipmap == null ? PackDirectives.Builder.SHADOW_COLOUR_DEFAULT.mipmap() : this.mipmap
            );
         }
      }
   }

   public record ShadowColour(TargetFormat.Resolution format, boolean clear, TargetDirectives.Colour clearColour, boolean declaresClearColour, boolean mipmap) {
   }

   public record ShadowDepth(boolean nearest, boolean mipmap) {
   }
}
