package dev.velorium.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public final class PanelButton extends Button {
   private static final int ICON_REST = -5592406;
   private static final int ICON_LIT = -9211021;
   private final ScreenDraw.@Nullable Icon icon;

   private PanelButton(int x, int y, int width, int height, Component message, ScreenDraw.@Nullable Icon icon, OnPress onPress) {
      super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
      this.icon = icon;
   }

   public static PanelButton of(int x, int y, int width, int height, Component message, Runnable action) {
      return new PanelButton(x, y, width, height, message, null, var1x -> action.run());
   }

   public static PanelButton of(int x, int y, int width, int height, Component message, Runnable action, @Nullable Tooltip tooltip) {
      PanelButton button = of(x, y, width, height, message, action);
      button.setTooltip(tooltip);
      return button;
   }

   public static PanelButton icon(int x, int y, int size, ScreenDraw.Icon icon, Component message, Runnable action) {
      PanelButton button = new PanelButton(x, y, size, size, message, icon, var1x -> action.run());
      button.setTooltip(Tooltip.create(message));
      return button;
   }

   protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
      ScreenDraw.button(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isHoveredOrFocused(), !this.isActive());
      if (this.icon == null) {
         this.extractDefaultLabel(graphics.textRendererForWidget(this, HoveredTextEffects.NONE));
      } else {
         this.icon
            .draw(
               graphics,
               this.getX() + (this.getWidth() - this.icon.width()) / 2,
               this.getY() + (this.getHeight() - this.icon.height()) / 2,
               this.isActive() && this.isHoveredOrFocused() ? -9211021 : -5592406
            );
      }
   }
}
