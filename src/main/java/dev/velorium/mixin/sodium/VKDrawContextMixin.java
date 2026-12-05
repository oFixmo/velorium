package dev.velorium.mixin.sodium;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.velorium.render.TerrainDraw;
import net.caffeinemc.mods.sodium.client.gpu.device.context.VKDrawContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   value = {VKDrawContext.class},
   remap = false
)
public abstract class VKDrawContextMixin {
   @Inject(
      method = {"setContext"},
      at = {@At("HEAD")}
   )
   private void velorium$bind(RenderPass pass, RenderPipeline pipeline, CallbackInfo callback) {
      TerrainDraw.bind(pass, pipeline);
   }
}
