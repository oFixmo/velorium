package dev.velorium.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import dev.velorium.mixin.game.RenderPipelinesAccessor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class GamePipelines {
   @Nullable
   private static RenderPipeline weatherDepthWrite;

   private GamePipelines() {
   }

   public static RenderPipeline armorTranslucent() {
      return RenderPipelines.WOLF_ARMOR_CRACKS;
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
      return RenderPipelines.WEATHER;
   }

   public static RenderPipeline weatherDepthWrite() {
      RenderPipeline built = weatherDepthWrite;
      if (built == null) {
         built = RenderPipeline.builder(new Snippet[]{RenderPipelinesAccessor.velorium$weatherSnippet()})
            .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/weather_depth_write"))
            .build();
         weatherDepthWrite = built;
      }

      return built;
   }
}
