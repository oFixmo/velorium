package dev.velorium.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.ContainerObjectSelectionList.Entry;

public class WidgetList<E extends Entry<E>> extends ContainerObjectSelectionList<E> {
   private static final int SCROLLBAR_INSET = 6;

   public WidgetList(Minecraft minecraft, int width, int height, int top, int itemHeight) {
      super(minecraft, width, height, top, itemHeight);
   }

   protected int scrollBarX() {
      return this.width - 6;
   }
}
