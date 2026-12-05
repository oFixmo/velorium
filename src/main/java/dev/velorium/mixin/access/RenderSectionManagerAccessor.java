package dev.velorium.mixin.access;

import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(
   value = {RenderSectionManager.class},
   remap = false
)
public interface RenderSectionManagerAccessor {
   @Accessor("needsRenderListUpdate")
   void velorium$setNeedsRenderListUpdate(boolean var1);

   @Accessor("frame")
   int velorium$getFrame();

   @Accessor("frame")
   void velorium$setFrame(int var1);

   @Accessor("cameraChanged")
   boolean velorium$cameraChanged();

   @Invoker("invalidateRenderLists")
   void velorium$invalidateRenderLists();
}
