package dev.velorium.screen;

import dev.velorium.pack.menu.MenuOption;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenAxis;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class SliderWidget extends ValueWidget {
   private static final int PREVIEW_WIDTH = 4;
   private static final int HANDLE_WIDTH = 6;
   private static final int VALUE_WIDTH = 35;
   private static final int WHITE = -1;
   private static final int TEXT_INSET = 7;
   private boolean dragging;

   public SliderWidget(MenuOption option) {
      super(option);
   }

   private int steps() {
      return Math.max(1, this.option.size() - 1);
   }

   private float position() {
      return (float)this.index / this.steps();
   }

   @Override
   public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered) {
      this.measure(35);
      if (!hovered && !this.isFocused()) {
         if (this.usedKeyboard) {
            this.usedKeyboard = false;
            this.dragging = false;
         }

         this.drawWithValue(graphics, false, this.position(), 4);
      } else {
         this.drawSlider(graphics);
      }

      int tipX = this.usedKeyboard ? this.bounds().right() : mouseX;
      int tipY = this.usedKeyboard ? this.bounds().position().y() : mouseY;
      if (Minecraft.getInstance().hasShiftDown()) {
         this.tooltip(graphics, SET_TO_DEFAULT, tipX, tipY, hovered);
      } else if (!this.host().showingComment()) {
         this.tooltip(graphics, this.plainLabel(), tipX, tipY, hovered);
      }

      if (this.usedKeyboard && !this.isFocused()) {
         this.usedKeyboard = false;
         this.release();
      }

      if (this.dragging && !this.usedKeyboard) {
         if (!hovered) {
            this.release();
         }

         this.drag(mouseX);
      }
   }

   private void drawSlider(GuiGraphicsExtractor graphics) {
      ScreenRectangle at = this.bounds();
      int x = at.position().x();
      int y = at.position().y();
      ScreenDraw.button(graphics, x, y, at.width(), at.height(), this.isFocused(), this.forced());
      ScreenDraw.button(graphics, x + 2, y + 2, at.width() - 4, at.height() - 4, false, true);
      int space = at.width() - 8 - 6;
      int handle = x + 4 + (int)(this.position() * space);
      ScreenDraw.button(graphics, handle, y + 4, 6, at.height() - 8, this.dragging, false);
      Font font = Minecraft.getInstance().font;
      Component value = this.valueText();
      graphics.text(font, value, at.getCenterInAxis(ScreenAxis.HORIZONTAL) - font.width(value) / 2, y + 7, -1);
   }

   private void drag(int mouseX) {
      ScreenRectangle at = this.bounds();
      float across = Mth.clamp((float)(mouseX - (at.position().x() + 4)) / (at.width() - 8), 0.0F, 1.0F);
      int wanted = Math.min(this.option.size() - 1, (int)(across * this.option.size()));
      if (this.index != wanted) {
         this.index = wanted;
         this.updateLabels();
      }
   }

   private void release() {
      this.dragging = false;
      this.queue();
      this.host().refresh();
      ScreenDraw.clickSound();
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() != 1) {
         return false;
      } else if (this.forced()) {
         return true;
      } else if (Minecraft.getInstance().hasShiftDown()) {
         if (this.originalValue()) {
            this.host().refresh();
         }

         ScreenDraw.clickSound();
         return true;
      } else {
         this.dragging = true;
         ScreenDraw.clickSound();
         return true;
      }
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (this.forced()) {
         return event.isConfirmation();
      } else if (event.isConfirmation()) {
         if (event.hasShiftDown()) {
            if (this.originalValue()) {
               this.host().refresh();
            }

            ScreenDraw.clickSound();
            return true;
         } else {
            this.dragging = !this.dragging;
            this.usedKeyboard = true;
            ScreenDraw.clickSound();
            return true;
         }
      } else if (this.dragging && this.usedKeyboard && (event.isLeft() || event.isRight())) {
         this.index = Mth.clamp(this.index + (event.isLeft() ? -1 : 1), 0, this.steps());
         this.updateLabels();
         return true;
      } else {
         return false;
      }
   }

   public boolean mouseReleased(MouseButtonEvent event) {
      if (event.button() != 1) {
         return super.mouseReleased(event);
      } else {
         this.release();
         return true;
      }
   }
}
