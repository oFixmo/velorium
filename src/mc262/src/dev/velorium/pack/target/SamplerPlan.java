package dev.velorium.pack.target;

import dev.velorium.pack.model.ProgramNames;
import dev.velorium.pack.model.TargetName;
import dev.velorium.pack.texture.CustomImages;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class SamplerPlan {
   private static final Set<String> DEPTH = Set.of("depthtex0", "depthtex1", "depthtex2", "gdepthtex");
   private static final Set<String> SHADOW_DEPTH = Set.of("shadowtex0", "shadowtex1", "shadow", "watershadow", "shadowtex0HW", "shadowtex1HW");
   private static final Set<String> DISTANT_DEPTH = Set.of("dhDepthTex", "dhDepthTex0", "dhDepthTex1");
   private static final String SHADOW_COLOUR_PREFIX = "shadowcolor";
   private static final String NOISE = "noisetex";
   private static final String WATER_SHADOW = "watershadow";
   private static final String FORGED = "ofPackTexture_";
   private static final String CENTER_DEPTH = "ofCenterDepthSmooth";
   private static final int MAX_SHADOW_COLOURS = 8;
   public static final int DEFAULT_TARGET = 0;
   private static final String FLAT = "sampler2D";
   private final List<SamplerPlan.Binding> bindings;
   private final Map<String, SamplerPlan.Binding> byName;
   private final boolean waterShadow;

   private SamplerPlan(List<SamplerPlan.Binding> bindings) {
      this.bindings = List.copyOf(bindings);
      Map<String, SamplerPlan.Binding> byName = new LinkedHashMap<>();
      bindings.forEach(binding -> byName.putIfAbsent(binding.sampler(), binding));
      this.byName = Map.copyOf(byName);
      this.waterShadow = byName.containsKey("watershadow");
   }

   public static SamplerPlan.Kind classify(String name, String type) {
      return classify(name, type, Set.of());
   }

   public static SamplerPlan.Kind classify(String name, String type, Set<String> supplied) {
      return classify(name, type, supplied, CustomImages.names());
   }

   public static SamplerPlan.Kind classify(String name, String type, Set<String> supplied, Set<String> images) {
      if (images.contains(CustomImages.originalName(name))) {
         return SamplerPlan.Kind.CUSTOM_IMAGE;
      } else if (type != null && SamplerTypes.refused(type)) {
         return SamplerPlan.Kind.UNBINDABLE;
      } else {
         return supplied.contains(name) ? SamplerPlan.Kind.PACK_TEXTURE : classify(name);
      }
   }

   public static boolean depthCopy(String name) {
      return name.equals("depthtex1") || name.equals("depthtex2");
   }

   public static boolean preHandCopy(String name) {
      return name.equals("depthtex2");
   }

   public static boolean distantWithoutWater(String name) {
      return name.equals("dhDepthTex1");
   }

   public static String forged(String sampler) {
      return "ofPackTexture_" + sampler;
   }

   public static String centerDepth() {
      return "ofCenterDepthSmooth";
   }

   public static String behind(String sampler) {
      return sampler.startsWith("ofPackTexture_") ? sampler.substring("ofPackTexture_".length()) : sampler;
   }

   public static SamplerPlan.Kind classify(String name) {
      if (name.startsWith("ofPackTexture_")) {
         return SamplerPlan.Kind.PACK_TEXTURE;
      } else if (name.equals("ofCenterDepthSmooth")) {
         return SamplerPlan.Kind.CENTER_DEPTH;
      } else if (TargetName.index(name).isPresent()) {
         return SamplerPlan.Kind.COLORTEX;
      } else if (TargetName.imageIndex(name).isPresent()) {
         return SamplerPlan.Kind.COLOUR_IMAGE;
      } else if (DEPTH.contains(name)) {
         return SamplerPlan.Kind.DEPTH;
      } else if (SHADOW_DEPTH.contains(name)) {
         return SamplerPlan.Kind.SHADOW_DEPTH;
      } else if (DISTANT_DEPTH.contains(name)) {
         return SamplerPlan.Kind.DISTANT_DEPTH;
      } else if (isShadowColour(name)) {
         return SamplerPlan.Kind.SHADOW_COLOUR;
      } else {
         return name.equals("noisetex") ? SamplerPlan.Kind.NOISE : SamplerPlan.Kind.UNSERVED;
      }
   }

   public static SamplerPlan of(List<String> declared, TargetPlan plan, String program) {
      return of(declared, Map.of(), plan, program);
   }

   public static SamplerPlan of(List<String> declared, Map<String, String> types, TargetPlan plan, String program) {
      return of(declared, types, plan, program, Set.of(), Set.of());
   }

   public static SamplerPlan of(List<String> declared, Map<String, String> types, TargetPlan plan, String program, Set<String> supplied) {
      return of(declared, types, plan, program, supplied, Set.of());
   }

   public static SamplerPlan of(List<String> declared, Map<String, String> types, TargetPlan plan, String program, Set<String> supplied, Set<String> pictures) {
      return of(
         declared,
         types,
         plan,
         plan.schedule().step(program),
         standing(plan, program, supplied),
         byDefault(standing(plan, program, pictures)),
         fullscreen(program)
      );
   }

   public static SamplerPlan of(List<String> declared, Map<String, String> types, TargetPlan plan, Optional<TargetSchedule.Bound> step) {
      return of(declared, types, plan, step, Set.of());
   }

   public static SamplerPlan of(List<String> declared, Map<String, String> types, TargetPlan plan, Optional<TargetSchedule.Bound> step, Set<String> supplied) {
      return of(declared, types, plan, step, supplied, SamplerPlan.Kind.UNSERVED, false);
   }

   private static SamplerPlan of(
      List<String> declared,
      Map<String, String> types,
      TargetPlan plan,
      Optional<TargetSchedule.Bound> step,
      Set<String> supplied,
      SamplerPlan.Kind stands,
      boolean fullscreen
   ) {
      List<SamplerPlan.Binding> bindings = new ArrayList<>();
      SamplerPlan.Kind byDefault = fullscreen ? stands : SamplerPlan.Kind.UNSERVED;
      Set<String> images = CustomImages.names();

      for (String name : declared) {
         String type = types.get(name);
         SamplerPlan.Kind kind = classify(name, type, supplied, images);
         if (fullscreen && takesDefault(name, type, supplied, images)) {
            if (byDefault == SamplerPlan.Kind.COLORTEX && plan.allocated().contains(0)) {
               bindings.add(new SamplerPlan.Binding(name, SamplerPlan.Kind.COLORTEX, 0, side(step, 0), true));
               continue;
            }

            if (byDefault == SamplerPlan.Kind.PACK_TEXTURE) {
               bindings.add(new SamplerPlan.Binding(name, SamplerPlan.Kind.PACK_TEXTURE, -1, TargetSchedule.Side.MAIN, true));
               continue;
            }
         }

         if (kind == SamplerPlan.Kind.SHADOW_COLOUR) {
            bindings.add(new SamplerPlan.Binding(name, kind, shadowColour(name), TargetSchedule.Side.MAIN, false));
         } else if (kind != SamplerPlan.Kind.COLORTEX && kind != SamplerPlan.Kind.COLOUR_IMAGE) {
            bindings.add(new SamplerPlan.Binding(name, kind, -1, TargetSchedule.Side.MAIN, false));
         } else {
            int index = (kind == SamplerPlan.Kind.COLORTEX ? TargetName.index(name) : TargetName.imageIndex(name)).orElse(-1);
            if (!plan.allocated().contains(index)) {
               bindings.add(new SamplerPlan.Binding(name, SamplerPlan.Kind.UNSERVED, -1, TargetSchedule.Side.MAIN, false));
            } else {
               bindings.add(new SamplerPlan.Binding(name, kind, index, side(step, index), false));
            }
         }
      }

      return new SamplerPlan(bindings);
   }

   private static TargetSchedule.Side side(Optional<TargetSchedule.Bound> step, int index) {
      return step.<TargetSchedule.Side>map(bound -> bound.read(index)).orElse(TargetSchedule.Side.MAIN);
   }

   private static boolean flat(String type) {
      return "sampler2D".equals(type);
   }

   public static boolean takesDefault(String name, String type, Set<String> supplied, Set<String> images) {
      return classify(name, type, supplied, images) == SamplerPlan.Kind.UNSERVED && flat(type);
   }

   public static SamplerPlan.Kind byDefault(Set<String> pictures) {
      return pictures.contains(TargetName.canonical(0)) ? SamplerPlan.Kind.PACK_TEXTURE : SamplerPlan.Kind.COLORTEX;
   }

   public static boolean fullscreen(String program) {
      return stageOf(TargetName.bareName(program)) != null;
   }

   private static Set<String> standing(TargetPlan plan, String program, Set<String> supplied) {
      String bare = TargetName.bareName(program);
      String stage = stageOf(bare);
      if (!supplied.isEmpty() && stage != null) {
         String upTo = ProgramNames.computeBase(bare).orElse(bare);
         Set<String> abandoned = new LinkedHashSet<>();

         for (String earlier : plan.running()) {
            if (!ProgramNames.before(earlier, upTo)) {
               break;
            }

            if (stage.equals(stageOf(earlier))) {
               plan.writes(earlier).forEach(index -> {
                  abandoned.add(TargetName.canonical(index));
                  TargetName.legacyAlias(index).ifPresent(abandoned::add);
               });
            }
         }

         if (stage.equals("deferred") || stage.equals("composite")) {
            for (TargetSchedule.Bound bound : plan.schedule().steps()) {
               String family = ProgramNames.familyOf(bound.program());
               if (!bound.fullscreen() && ProgramNames.geometry(family) && !ProgramNames.shadowGeometry(family)) {
                  bound.writes().forEach(index -> {
                     abandoned.add(TargetName.canonical(index));
                     TargetName.legacyAlias(index).ifPresent(abandoned::add);
                  });
               }
            }
         }

         if (abandoned.isEmpty()) {
            return supplied;
         } else {
            Set<String> left = new LinkedHashSet<>(supplied);
            left.removeAll(abandoned);
            return left;
         }
      } else {
         return supplied;
      }
   }

   private static String stageOf(String program) {
      String family = ProgramNames.familyOf(program);

      return switch (family) {
         case "begin", "prepare", "deferred", "composite" -> family;
         case "final" -> "composite";
         default -> null;
      };
   }

   public List<SamplerPlan.Binding> bindings() {
      return this.bindings;
   }

   public SamplerPlan.Binding binding(String sampler) {
      SamplerPlan.Binding found = this.byName.get(sampler);
      return found == null ? new SamplerPlan.Binding(sampler, SamplerPlan.Kind.UNSERVED, -1, TargetSchedule.Side.MAIN, false) : found;
   }

   public Map<SamplerPlan.Kind, List<String>> byKind() {
      Map<SamplerPlan.Kind, List<String>> grouped = new EnumMap<>(SamplerPlan.Kind.class);

      for (SamplerPlan.Binding binding : this.bindings) {
         grouped.computeIfAbsent(binding.kind(), var0 -> new ArrayList<>()).add(binding.sampler());
      }

      grouped.replaceAll((var0, names) -> List.copyOf(names));
      return grouped;
   }

   public List<String> unserved() {
      return this.named(SamplerPlan.Kind.UNSERVED);
   }

   public List<String> defaulted() {
      return this.bindings.stream().filter(SamplerPlan.Binding::defaulted).map(SamplerPlan.Binding::sampler).toList();
   }

   public List<String> unbindable() {
      return this.named(SamplerPlan.Kind.UNBINDABLE);
   }

   private List<String> named(SamplerPlan.Kind kind) {
      return this.bindings.stream().filter(binding -> binding.kind() == kind).map(SamplerPlan.Binding::sampler).toList();
   }

   public boolean withoutTranslucents(String name) {
      return withoutTranslucents(name, this.waterShadow);
   }

   public static boolean withoutTranslucents(String name, boolean waterShadow) {
      return name.equals("shadowtex1") || name.equals("shadowtex1HW") || waterShadow && name.equals("shadow");
   }

   public static int shadowColour(String name) {
      return name.equals("shadowcolor") ? 0 : name.charAt("shadowcolor".length()) - 48;
   }

   public static boolean isShadowColour(String name) {
      if (name.equals("shadowcolor")) {
         return true;
      } else if (!name.startsWith("shadowcolor")) {
         return false;
      } else {
         String digits = name.substring("shadowcolor".length());
         return digits.length() == 1 && Character.isDigit(digits.charAt(0)) ? digits.charAt(0) - '0' < 8 : false;
      }
   }

   public record Binding(String sampler, SamplerPlan.Kind kind, int index, TargetSchedule.Side side, boolean defaulted) {
   }

   public static enum Kind {
      COLORTEX,
      DEPTH,
      SHADOW_DEPTH,
      SHADOW_COLOUR,
      NOISE,
      PACK_TEXTURE,
      CENTER_DEPTH,
      DISTANT_DEPTH,
      CUSTOM_IMAGE,
      COLOUR_IMAGE,
      UNSERVED,
      UNBINDABLE;
   }
}
