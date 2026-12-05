package dev.velorium.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.velorium.render.BlockStateIds;
import dev.velorium.render.DisplayedItem;
import dev.velorium.render.EntityIdentifiers;
import dev.velorium.render.PackNameIds;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SolidBucketItem;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ItemStackRenderState.class})
public abstract class ItemStackRenderStateMixin implements DisplayedItem {
   @Unique
   private static final int BLOCK_ITEM = 1;
   @Unique
   @Nullable
   private Item velorium$item;
   @Unique
   @Nullable
   private Identifier velorium$model;
   @Unique
   private int velorium$heldBlockEntity;

   @Override
   public void velorium$displayedItem(@Nullable Item item, @Nullable Identifier modelId) {
      this.velorium$item = item;
      this.velorium$model = modelId;
   }

   @Nullable
   @Override
   public Item velorium$displayedItem() {
      return this.velorium$item;
   }

   @Nullable
   @Override
   public Identifier velorium$displayedModel() {
      return this.velorium$model;
   }

   @Inject(
      method = {"clear"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$forgetItem(CallbackInfo callback) {
      this.velorium$item = null;
      this.velorium$model = null;
   }

   @Inject(
      method = {"submit"},
      at = {@At("HEAD")},
      require = 1
   )
   private void velorium$begin(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, int overlayCoords, int outlineColor, CallbackInfo callback) {
      this.velorium$heldBlockEntity = EntityIdentifiers.blockEntity();
      Item item = this.velorium$item;
      if (item != null) {
         if (item instanceof BlockItem block && !(item instanceof SolidBucketItem)) {
            EntityIdentifiers.blockEntity(1);
            EntityIdentifiers.item(Math.max(BlockStateIds.id(block.getBlock().defaultBlockState()), 0));
         } else {
            Identifier name = this.velorium$model != null ? this.velorium$model : BuiltInRegistries.ITEM.getKey(item);
            EntityIdentifiers.item(name == null ? -1 : PackNameIds.item(name));
         }
      }
   }

   @Inject(
      method = {"submit"},
      at = {@At("RETURN")},
      require = 1
   )
   private void velorium$end(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, int overlayCoords, int outlineColor, CallbackInfo callback) {
      EntityIdentifiers.blockEntity(this.velorium$heldBlockEntity);
      EntityIdentifiers.item(0);
   }
}
