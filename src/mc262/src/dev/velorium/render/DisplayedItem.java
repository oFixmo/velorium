package dev.velorium.render;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

public interface DisplayedItem {
   void velorium$displayedItem(@Nullable Item var1, @Nullable Identifier var2);

   @Nullable
   Item velorium$displayedItem();

   @Nullable
   Identifier velorium$displayedModel();
}
