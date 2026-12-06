package dev.velorium.sodium;

import dev.velorium.HostReport;
import dev.velorium.IrisBeside;
import dev.velorium.Velorium;
import dev.velorium.cache.ModuleCache;
import dev.velorium.render.DynamicResolution;
import dev.velorium.render.PackChoice;
import dev.velorium.render.QualityPresets;
import dev.velorium.render.ShadowAmortisation;
import dev.velorium.render.StartupGuard;
import dev.velorium.render.TerrainDraw;
import dev.velorium.render.UpscaleSettings;
import dev.velorium.screen.CompileCard;
import dev.velorium.screen.PackScreens;
import dev.velorium.settings.GraphicsApiChoice;
import dev.velorium.settings.QualityPreset;
import dev.velorium.settings.UpscaleMode;
import java.util.Set;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.ConfigState;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.option.Range;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.ModOptionsBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class ConfigEntry implements ConfigEntryPoint {
   private static final Identifier ICON = Identifier.fromNamespaceAndPath("velorium", "textures/gui/config-icon.png");
   private static final int THEME = -1759967;
   private static final Identifier FILTERING = Identifier.parse("sodium:quality.filtering_mode");
   private static final Identifier SHADOW_DISTANCE = Identifier.fromNamespaceAndPath("velorium", "shadow_distance");
   private static final Identifier RENDER_SCALE = Identifier.fromNamespaceAndPath("velorium", "render_scale");
   private static final Identifier SHADOW_MAP_SCALE = Identifier.fromNamespaceAndPath("velorium", "shadow_map_scale");
   private static final Identifier GRAPHICS_API = Identifier.fromNamespaceAndPath("velorium", "graphics_api");
   private static final Identifier MODULE_CACHE_CEILING = Identifier.fromNamespaceAndPath("velorium", "module_cache_ceiling");
   private static final Identifier SHADOW_AMORTISATION = Identifier.fromNamespaceAndPath("velorium", "shadow_amortisation");
   private static final Identifier TEMPORAL_FOLD = Identifier.fromNamespaceAndPath("velorium", "temporal_fold");
   private static final Identifier UPSCALING_MODE = Identifier.fromNamespaceAndPath("velorium", "upscaling_mode");
   private static final Identifier UPSCALING_CUSTOM = Identifier.fromNamespaceAndPath("velorium", "upscaling_custom");
   private static final Identifier FSR = Identifier.fromNamespaceAndPath("velorium", "fsr");
   private static final Identifier FSR_SHARPNESS = Identifier.fromNamespaceAndPath("velorium", "fsr_sharpness");
   private static final Identifier QUALITY_PRESET = Identifier.fromNamespaceAndPath("velorium", "quality_preset");
   private static final Identifier DYNAMIC_RESOLUTION = Identifier.fromNamespaceAndPath("velorium", "dynamic_resolution");
   private static final Identifier DYNAMIC_RESOLUTION_TARGET = Identifier.fromNamespaceAndPath("velorium", "dynamic_resolution_target");
   private static final Identifier COMPILE_CARD = Identifier.fromNamespaceAndPath("velorium", "compile_card");
   private static final Set<TextureFilteringMethod> WITHOUT_RGSS = Set.of(TextureFilteringMethod.NONE, TextureFilteringMethod.ANISOTROPIC);
   private static final Set<TextureFilteringMethod> EVERY_METHOD = Set.of(TextureFilteringMethod.values());

   public void registerConfigLate(ConfigBuilder builder) {
      ModOptionsBuilder options = builder.registerOwnModOptions()
         .setNonTintedIcon(ICON)
         .setColorTheme(builder.createColorTheme().setBaseThemeRGB(-1759967))
         .addPage(
            builder.createExternalPage()
               .setName(Component.translatable("options.velorium.packs_title"))
               .setScreenConsumer(parent -> Minecraft.getInstance().gui.setScreen(PackScreens.open(parent)))
         );
      if (!HostReport.otherBackend()) {
         options.addPage(
            builder.createOptionPage()
               .setName(Component.translatable("options.velorium.page_title"))
               .addOptionGroup(
                  builder.createOptionGroup()
                     .addOption(qualityPreset(builder))
                     .addOption(upscalingMode(builder))
                     .addOption(upscalingCustom(builder))
                     .addOption(fsr(builder))
                     .addOption(fsrSharpness(builder))
                     .addOption(dynamicResolution(builder))
                     .addOption(dynamicResolutionTarget(builder))
                     .addOption(renderScale(builder))
                     .addOption(shadowDistance(builder))
                     .addOption(shadowMapScale(builder))
                     .addOption(shadowAmortisation(builder))
                     .addOption(graphicsApi(builder))
                     .addOption(moduleCacheCeiling(builder))
                     .addOption(compileCard(builder))
               )
         );
      }

      // Sodium allows exactly one overlay per option and throws while building
      // its config when two mods overlay the same one (the 2026-12-06 crash:
      // "Multiple overlays for option 'sodium:quality.filtering_mode'! Sources:
      // iris and velorium"). Iris 1.12 registers an overlay for this very
      // option with the same policy as ours — RGSS removed while a pack is
      // active, every method otherwise — so whenever Iris is installed, its
      // overlay stands for both and ours is not registered at all. The old
      // condition skipped only when Iris was the one drawing (the OpenGL
      // backend); on Vulkan, with this mod drawing, both registered and the
      // game crashed on load. Against an Iris too old to overlay, nothing
      // restricts the choice while a pack draws: a cosmetic case, not a crash.
      if (!HostReport.otherBackend() && !IrisBeside.installed()) {
         options.registerOptionOverlay(
            FILTERING,
            builder.createEnumOption(FILTERING, TextureFilteringMethod.class)
               .setAllowedValuesProvider(state -> TerrainDraw.asked() ? WITHOUT_RGSS : EVERY_METHOD, new Identifier[]{ConfigState.UPDATE_ON_REBUILD})
         );
      }
   }

   private static OptionBuilder renderScale(ConfigBuilder builder) {
      return builder.createIntegerOption(RENDER_SCALE)
         .setName(Component.translatable("options.velorium.render_scale"))
         .setTooltip(var0x -> Component.translatable("options.velorium.render_scale_tooltip"))
         .setDefaultValue(100)
         .setRange(new Range(25, 100, 5))
         .setBinding(percent -> PackChoice.renderScale(Velorium.platform().gameDirectory(), percent), PackChoice::renderScale)
         .setValueFormatter(percent -> Component.literal(percent + "%"))
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder shadowMapScale(ConfigBuilder builder) {
      return builder.createIntegerOption(SHADOW_MAP_SCALE)
         .setName(Component.translatable("options.velorium.shadow_map_scale"))
         .setTooltip(var0x -> Component.translatable("options.velorium.shadow_map_scale_tooltip"))
         .setDefaultValue(100)
         .setRange(new Range(25, 100, 5))
         .setBinding(percent -> PackChoice.shadowMapScale(Velorium.platform().gameDirectory(), percent), PackChoice::shadowMapScale)
         .setValueFormatter(percent -> Component.literal(percent + "%"))
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder graphicsApi(ConfigBuilder builder) {
      return builder.createEnumOption(GRAPHICS_API, GraphicsApiChoice.class)
         .setName(Component.translatable("options.velorium.crash_graphics_api"))
         .setTooltip(var0x -> Component.translatable("options.velorium.crash_graphics_api_tooltip"))
         .setDefaultValue(GraphicsApiChoice.DEFAULT)
         .setBinding(chosen -> {
            GraphicsApiChoice.write(Velorium.platform().gameDirectory(), chosen);
            StartupGuard.forget();
         }, GraphicsApiChoice::read)
         .setElementNameProvider(chosen -> {
            return Component.translatable(switch (chosen) {
               case VULKAN -> "options.velorium.crash_graphics_api.vulkan";
               case OPENGL -> "options.velorium.crash_graphics_api.opengl";
               case GAME -> "options.velorium.crash_graphics_api.game";
            });
         })
         .setStorageHandler(() -> {});
   }

   private static OptionBuilder upscalingMode(ConfigBuilder builder) {
      return builder.createEnumOption(UPSCALING_MODE, UpscaleMode.class)
         .setName(Component.translatable("options.velorium.upscaling_mode"))
         .setTooltip(var0x -> Component.translatable("options.velorium.upscaling_mode_tooltip"))
         .setDefaultValue(UpscaleMode.DEFAULT)
         .setBinding(UpscaleSettings::setMode, UpscaleSettings::mode)
         .setElementNameProvider(chosen -> {
            return Component.translatable(switch (chosen) {
               case OFF -> "options.velorium.upscaling_mode.off";
               case QUALITY -> "options.velorium.upscaling_mode.quality";
               case BALANCED -> "options.velorium.upscaling_mode.balanced";
               case PERFORMANCE -> "options.velorium.upscaling_mode.performance";
               case ULTRA_PERFORMANCE -> "options.velorium.upscaling_mode.ultra_performance";
               case CUSTOM -> "options.velorium.upscaling_mode.custom";
            });
         })
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder upscalingCustom(ConfigBuilder builder) {
      return builder.createIntegerOption(UPSCALING_CUSTOM)
         .setName(Component.translatable("options.velorium.upscaling_custom"))
         .setTooltip(var0x -> Component.translatable("options.velorium.upscaling_custom_tooltip"))
         .setDefaultValue(67)
         .setRange(new Range(25, 100, 1))
         .setBinding(UpscaleSettings::setCustomPercent, UpscaleSettings::customPercent)
         .setValueFormatter(percent -> Component.literal(percent + "%"))
         .setEnabledProvider(state -> state.readEnumOption(UPSCALING_MODE, UpscaleMode.class) == UpscaleMode.CUSTOM, new Identifier[]{UPSCALING_MODE})
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder qualityPreset(ConfigBuilder builder) {
      return builder.createEnumOption(QUALITY_PRESET, QualityPreset.class)
         .setName(Component.translatable("options.velorium.quality_preset"))
         .setTooltip(var0x -> Component.translatable("options.velorium.quality_preset_tooltip"))
         .setDefaultValue(QualityPreset.CUSTOM)
         .setBinding(QualityPresets::apply, QualityPresets::current)
         .setElementNameProvider(chosen -> {
            return Component.translatable(switch (chosen) {
               case POTATO -> "options.velorium.quality_preset.potato";
               case LOW -> "options.velorium.quality_preset.low";
               case BALANCED -> "options.velorium.quality_preset.balanced";
               case QUALITY -> "options.velorium.quality_preset.quality";
               case CUSTOM -> "options.velorium.quality_preset.custom";
            });
         })
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder fsr(ConfigBuilder builder) {
      return builder.createBooleanOption(FSR)
         .setName(Component.translatable("options.velorium.fsr"))
         .setTooltip(var0x -> Component.translatable("options.velorium.fsr_tooltip"))
         .setDefaultValue(false)
         .setBinding(UpscaleSettings::setFsrEnabled, UpscaleSettings::fsrEnabled)
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder fsrSharpness(ConfigBuilder builder) {
      return builder.createIntegerOption(FSR_SHARPNESS)
         .setName(Component.translatable("options.velorium.fsr_sharpness"))
         .setTooltip(var0x -> Component.translatable("options.velorium.fsr_sharpness_tooltip"))
         .setDefaultValue(UpscaleSettings.SHARPNESS_DEFAULT)
         .setRange(new Range(0, 100, 5))
         .setBinding(UpscaleSettings::setSharpness, UpscaleSettings::sharpness)
         .setValueFormatter(percent -> Component.literal(percent + "%"))
         .setEnabledProvider(state -> state.readBooleanOption(FSR), new Identifier[]{FSR})
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.LOW);
   }

   private static OptionBuilder dynamicResolution(ConfigBuilder builder) {
      return builder.createBooleanOption(DYNAMIC_RESOLUTION)
         .setName(Component.translatable("options.velorium.dynamic_resolution"))
         .setTooltip(var0x -> Component.translatable("options.velorium.dynamic_resolution_tooltip"))
         .setDefaultValue(false)
         .setBinding(DynamicResolution::setEnabled, DynamicResolution::enabled)
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder dynamicResolutionTarget(ConfigBuilder builder) {
      return builder.createIntegerOption(DYNAMIC_RESOLUTION_TARGET)
         .setName(Component.translatable("options.velorium.dynamic_resolution_target"))
         .setTooltip(var0x -> Component.translatable("options.velorium.dynamic_resolution_target_tooltip"))
         .setDefaultValue(DynamicResolution.TARGET_DEFAULT)
         .setRange(new Range(30, 120, 5))
         .setBinding(DynamicResolution::setTargetFps, DynamicResolution::targetFps)
         .setValueFormatter(fps -> Component.literal(fps + " fps"))
         .setEnabledProvider(state -> state.readBooleanOption(DYNAMIC_RESOLUTION), new Identifier[]{DYNAMIC_RESOLUTION})
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder shadowAmortisation(ConfigBuilder builder) {
      return builder.createIntegerOption(SHADOW_AMORTISATION)
         .setName(Component.translatable("options.velorium.shadow_amortisation"))
         .setTooltip(var0x -> Component.translatable("options.velorium.shadow_amortisation_tooltip"))
         .setDefaultValue(0)
         .setRange(new Range(0, 2, 1))
         .setBinding(ShadowAmortisation::setFrames, ShadowAmortisation::frames)
         .setValueFormatter(frames -> {
            return switch (frames) {
               case 0 -> Component.translatable("options.velorium.shadow_amortisation_off");
               case 1 -> Component.translatable("options.velorium.shadow_amortisation_frame", new Object[]{frames});
               default -> Component.translatable("options.velorium.shadow_amortisation_frames", new Object[]{frames});
            };
         })
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }

   private static OptionBuilder moduleCacheCeiling(ConfigBuilder builder) {
      return builder.createIntegerOption(MODULE_CACHE_CEILING)
         .setName(Component.translatable("options.velorium.module_cache_ceiling"))
         .setTooltip(var0x -> Component.translatable("options.velorium.module_cache_ceiling_tooltip"))
         .setDefaultValue(512)
         .setRange(new Range(128, 2048, 128))
         .setBinding(ModuleCache::setCeilingMib, ModuleCache::ceilingMib)
         .setValueFormatter(mib -> Component.literal(mib + " MiB"))
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.LOW);
   }

   private static OptionBuilder compileCard(ConfigBuilder builder) {
      return builder.createBooleanOption(COMPILE_CARD)
         .setName(Component.translatable("options.velorium.compile_card"))
         .setTooltip(var0x -> Component.translatable("options.velorium.compile_card_tooltip"))
         .setDefaultValue(true)
         .setBinding(CompileCard::setWanted, CompileCard::wanted)
         .setStorageHandler(() -> {});
   }

   private static OptionBuilder shadowDistance(ConfigBuilder builder) {
      return builder.createIntegerOption(SHADOW_DISTANCE)
         .setName(Component.translatable("options.velorium.shadow_distance"))
         .setTooltip(
            var0x -> Component.translatable(
               TerrainDraw.forcedShadowDistanceChunks().isPresent() ? "options.velorium.shadow_distance_forced" : "options.velorium.shadow_distance_tooltip"
            )
         )
         .setDefaultValue(32)
         .setRange(new Range(0, 32, 1))
         .setBinding(
            chunks -> PackChoice.shadowDistance(Velorium.platform().gameDirectory(), chunks), () -> Math.clamp((long)TerrainDraw.shadowDistanceChunks(), 0, 32)
         )
         .setValueFormatter(chunks -> (Component)(chunks <= 0 ? CommonComponents.OPTION_OFF : Component.translatable("options.chunks", new Object[]{chunks})))
         .setEnabledProvider(var0x -> TerrainDraw.forcedShadowDistanceChunks().isEmpty(), new Identifier[]{ConfigState.UPDATE_ON_REBUILD})
         .setStorageHandler(() -> {})
         .setImpact(OptionImpact.HIGH);
   }
}
