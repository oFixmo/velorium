package dev.velorium.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;

// 26.2 form: the game names these pipelines directly here — the translucent
// armour pass is ARMOR_TRANSLUCENT, weather comes in depth-write and
// no-depth-write flavours, and there is no weather snippet to rebuild a
// depth-write variant from, so both are the game's own.
public final class GamePipelines {
   private GamePipelines() {
   }

   public static RenderPipeline armorTranslucent() {
      return RenderPipelines.ARMOR_TRANSLUCENT;
   }

   public static boolean solidPhase(RenderPipeline pipeline) {
      return pipeline == RenderPipelines.BANNER_PATTERN;
   }

   @Nullable
   public static RenderPipeline textBackground() {
      return null;
   }

   @Nullable
   public static RenderPipeline textBackgroundSeeThrough() {
      return null;
   }

   public static RenderPipeline weather() {
      return RenderPipelines.WEATHER_NO_DEPTH_WRITE;
   }

   public static RenderPipeline weatherDepthWrite() {
      return RenderPipelines.WEATHER_DEPTH_WRITE;
   }
}
