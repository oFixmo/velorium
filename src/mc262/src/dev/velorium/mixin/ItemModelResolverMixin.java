package dev.velorium.mixin;

import dev.velorium.render.DisplayedItem;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ItemModelResolver.class})
public abstract class ItemModelResolverMixin {
   @Inject(
      method = {"appendItemLayers"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$rememberItem(
      ItemStackRenderState output, ItemStack item, ItemDisplayContext displayContext, Level level, ItemOwner owner, int seed, CallbackInfo callback
   ) {
      ((DisplayedItem)output).velorium$displayedItem(item.getItem(), (Identifier)item.get(DataComponents.ITEM_MODEL));
   }
}
