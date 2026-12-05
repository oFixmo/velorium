package dev.velorium;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class ScreenText {
   public static final String PACKS_TITLE = "options.velorium.packs_title";
   public static final String PAGE_TITLE = "options.velorium.page_title";
   public static final String CRASH_API = "options.velorium.crash_graphics_api";
   public static final String CRASH_API_TOOLTIP = "options.velorium.crash_graphics_api_tooltip";
   public static final String CRASH_API_VULKAN = "options.velorium.crash_graphics_api.vulkan";
   public static final String CRASH_API_OPENGL = "options.velorium.crash_graphics_api.opengl";
   public static final String CRASH_API_GAME = "options.velorium.crash_graphics_api.game";
   public static final String SHADOW_DISTANCE = "options.velorium.shadow_distance";
   public static final String SHADOW_DISTANCE_TOOLTIP = "options.velorium.shadow_distance_tooltip";
   public static final String SHADOW_DISTANCE_FORCED = "options.velorium.shadow_distance_forced";
   public static final String SHADOW_MAP_SCALE = "options.velorium.shadow_map_scale";
   public static final String SHADOW_MAP_SCALE_TOOLTIP = "options.velorium.shadow_map_scale_tooltip";
   public static final String RENDER_SCALE = "options.velorium.render_scale";
   public static final String RENDER_SCALE_TOOLTIP = "options.velorium.render_scale_tooltip";
   public static final String TEMPORAL_FOLD = "options.velorium.temporal_fold";
   public static final String TEMPORAL_FOLD_TOOLTIP = "options.velorium.temporal_fold_tooltip";
   public static final String MODULE_CACHE_CEILING = "options.velorium.module_cache_ceiling";
   public static final String MODULE_CACHE_CEILING_TOOLTIP = "options.velorium.module_cache_ceiling_tooltip";
   public static final String COMPILE_CARD = "options.velorium.compile_card";
   public static final String COMPILE_CARD_TOOLTIP = "options.velorium.compile_card_tooltip";
   public static final String SHADOW_AMORTISATION = "options.velorium.shadow_amortisation";
   public static final String SHADOW_AMORTISATION_TOOLTIP = "options.velorium.shadow_amortisation_tooltip";
   public static final String SHADOW_AMORTISATION_OFF = "options.velorium.shadow_amortisation_off";
   public static final String SHADOW_AMORTISATION_FRAME = "options.velorium.shadow_amortisation_frame";
   public static final String SHADOW_AMORTISATION_FRAMES = "options.velorium.shadow_amortisation_frames";
   public static final String SELECT_TITLE = "pack.velorium.select_title";
   public static final String CONFIGURE_TITLE = "pack.velorium.configure_title";
   public static final String TITLE = "options.velorium.title";
   public static final String PACKS = "options.velorium.packs";
   public static final String APPLY = "options.velorium.apply";
   public static final String FOLDER = "options.velorium.folder";
   public static final String GUI_HIDE = "options.velorium.gui_hide";
   public static final String GUI_SHOW = "options.velorium.gui_show";
   public static final String RESET = "options.velorium.reset";
   public static final String RESET_TOOLTIP = "options.velorium.reset_tooltip";
   public static final String IMPORT_TOOLTIP = "options.velorium.import_tooltip";
   public static final String EXPORT_TOOLTIP = "options.velorium.export_tooltip";
   public static final String RESET_CONFIRM = "options.velorium.reset_confirm";
   public static final String RESET_CONFIRM_DETAIL = "options.velorium.reset_confirm_detail";
   public static final String RELOAD = "options.velorium.reload";
   public static final String FULLSCREEN = "options.velorium.fullscreen";
   public static final String SET_TO_DEFAULT = "options.velorium.set_to_default";
   public static final String PROFILE = "options.velorium.profile";
   public static final String PROFILE_CUSTOM = "options.velorium.profile_custom";
   public static final String SHADERS_ENABLED = "options.velorium.shaders_enabled";
   public static final String SHADERS_DISABLED = "options.velorium.shaders_disabled";
   public static final String SHADERS_NONE_PRESENT = "options.velorium.shaders_none_present";
   public static final String PACK_DROP = "options.velorium.pack_drop";
   public static final String ADDED_PACK = "options.velorium.added_pack";
   public static final String ADDED_PACKS = "options.velorium.added_packs";
   public static final String FAILED_ADD = "options.velorium.failed_add";
   public static final String FAILED_ADD_SINGLE = "options.velorium.failed_add_single";
   public static final String COPY_ERROR = "options.velorium.copy_error";
   public static final String COPY_ERROR_EXISTS = "options.velorium.copy_error_exists";
   public static final String TOO_MANY_FILES = "options.velorium.too_many_files";
   public static final String IMPORTED_SETTINGS = "options.velorium.imported_settings";
   public static final String FAILED_IMPORT = "options.velorium.failed_import";
   public static final String FORCED = "options.velorium.forced";
   public static final String REMOVED = "options.velorium.removed";
   public static final String ERROR = "options.velorium.error";
   public static final String NO_PACK = "options.velorium.no_pack";
   public static final String PACK_OFF = "options.velorium.pack_off";
   public static final String PACK_MISSING = "options.velorium.pack_missing";
   public static final String NO_SETTINGS = "options.velorium.no_settings";
   public static final String OPEN_SETTINGS = "key.velorium.open_settings";
   public static final String RELOAD_PACK = "key.velorium.reload_pack";
   public static final String PACK_RELOADED = "options.velorium.pack_reloaded";
   public static final String RELOAD_FAILED = "options.velorium.reload_failed";
   public static final String TOGGLE_SHADERS = "key.velorium.toggle_shaders";
   public static final String TOGGLE_HUD = "key.velorium.toggle_hud";
   public static final String SHADERS_TOGGLED = "options.velorium.shaders_toggled";
   public static final String SHADERS_TURNED_OFF = "options.velorium.shaders_turned_off";
   public static final String TOGGLE_FAILED = "options.velorium.toggle_failed";
   public static final String OTHER_BACKEND = "options.velorium.other_backend";
   public static final String GRAPHICS_API = "options.graphicsApi";
   public static final String GRAPHICS_API_VULKAN = "options.graphicsApi.vulkan";
   public static final String GRAPHICS_API_OPENGL = "options.graphicsApi.opengl";
   public static final String BACKEND_PLACEHOLDER = "options.velorium.backend_placeholder";
   public static final String BACKEND_SWITCH = "options.velorium.backend_switch";
   public static final String BACKEND_RETURN = "options.velorium.backend_return";
   public static final String COMPILING = "overlay.velorium.compiling";
   public static final String COMPILED = "overlay.velorium.compiled";
   public static final String KEY_CATEGORY = "key.category.velorium.keybinds";
   public static final int MODIFIED = -14006;

   public static MutableComponent fromPack(String text) {
      return Component.literal(text);
   }

   private ScreenText() {
   }
}
