package dev.velorium.screen;

import dev.velorium.ScreenText;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

public abstract class OptionWidget extends PageWidget {
   private static final Component DIVIDER = Component.literal(": ");
   private static final int WHITE = -1;
   private static final int TEXT_INSET = 7;
   private static final int LABEL_INSET = 6;
   protected static final Component SET_TO_DEFAULT = Component.translatable("options.velorium.set_to_default").withStyle(ChatFormatting.GREEN);
   @Nullable
   private ScreenHost host;
   private MutableComponent label = Component.empty();
   private MutableComponent plainLabel = Component.empty();
   @Nullable
   private Component trimmedLabel;
   @Nullable
   private Component valueLabel;
   private boolean labelTrimmed;
   private int maxLabelWidth;
   private int valueSectionWidth;
   protected boolean usedKeyboard;

   @Override
   public void init(ScreenHost host) {
      this.host = host;
      this.valueLabel = null;
      this.trimmedLabel = null;
   }

   protected final ScreenHost host() {
      if (this.host == null) {
         throw new IllegalStateException("the page was drawn before it was built");
      } else {
         return this.host;
      }
   }

   protected abstract String name();

   protected abstract Component valueLabel();

   protected abstract boolean nextValue();

   protected abstract boolean previousValue();

   protected abstract boolean originalValue();

   protected abstract boolean modified();

   protected abstract Optional<String> comment();

   protected final void setLabel(MutableComponent name) {
      this.plainLabel = name;
      this.label = name.copy().append(DIVIDER);
   }

   protected final Component plainLabel() {
      return this.plainLabel;
   }

   protected final Component valueText() {
      return (Component)(this.valueLabel == null ? Component.empty() : this.valueLabel);
   }

   protected final boolean forced() {
      return this.host().values().forced(this.name());
   }

   @Override
   protected Component narration() {
      return CommonComponents.optionNameValue(this.plainLabel, this.valueText());
   }

   @Override
   public Optional<Component> commentTitle() {
      return Optional.of(this.plainLabel);
   }

   @Override
   public Optional<Component> commentBody() {
      return this.comment().map(ScreenText::fromPack);
   }

   protected final void measure(int minValueSectionWidth) {
      this.usedKeyboard = this.isFocused();
      if (this.valueLabel == null) {
         this.valueLabel = this.valueLabel();
      }

      Font font = Minecraft.getInstance().font;
      this.valueSectionWidth = Math.max(minValueSectionWidth, font.width(this.valueLabel) + 8);
      this.maxLabelWidth = this.bounds().width() - 8 - this.valueSectionWidth;
      if (this.trimmedLabel == null || font.width(this.label) > this.maxLabelWidth != this.labelTrimmed) {
         this.updateLabels();
      }

      this.labelTrimmed = font.width(this.label) > this.maxLabelWidth;
   }

   protected final void updateLabels() {
      Font font = Minecraft.getInstance().font;
      MutableComponent cut = ScreenDraw.shorten(font, this.label.copy(), this.maxLabelWidth);
      this.trimmedLabel = this.modified() ? cut.withColor(-14006) : cut;
      this.valueLabel = this.valueLabel();
   }

   protected final void drawWithValue(GuiGraphicsExtractor graphics, boolean hovered) {
      this.drawWithValue(graphics, hovered, -1.0F, 0);
   }

   protected final void drawWithValue(GuiGraphicsExtractor graphics, boolean hovered, float sliderPosition, int sliderWidth) {
      ScreenRectangle at = this.bounds();
      int x = at.position().x();
      int y = at.position().y();
      ScreenDraw.button(graphics, x, y, at.width(), at.height(), hovered, this.forced());
      ScreenDraw.button(graphics, at.right() - (this.valueSectionWidth + 2), y + 2, this.valueSectionWidth, at.height() - 4, false, true);
      if (sliderPosition >= 0.0F) {
         int space = this.valueSectionWidth - 4 - sliderWidth;
         int position = at.right() - this.valueSectionWidth + (int)(sliderPosition * space);
         ScreenDraw.button(graphics, position, y + 4, sliderWidth, at.height() - 8, false, false);
      }

      Font font = Minecraft.getInstance().font;
      graphics.text(font, this.trimmedLabel, x + 6, y + 7, -1);
      graphics.text(font, this.valueLabel, at.right() - 2 - this.valueSectionWidth / 2 - font.width(this.valueLabel) / 2, y + 7, -1);
   }

   protected final void tryTooltip(GuiGraphicsExtractor graphics, int x, int y, boolean hovered) {
      if (Minecraft.getInstance().hasShiftDown()) {
         this.tooltip(graphics, SET_TO_DEFAULT, x, y, hovered);
      } else if (this.labelTrimmed && !this.host().showingComment()) {
         this.tooltip(graphics, this.plainLabel, x, y, hovered);
      }
   }

   protected final void tooltip(GuiGraphicsExtractor graphics, Component text, int x, int y, boolean hovered) {
      if (hovered) {
         this.host().onTop(() -> ScreenDraw.textPanel(Minecraft.getInstance().font, graphics, text, x + 2, y - 16));
      }
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() != 1 && event.button() != 3) {
         return super.mouseClicked(event, doubleClick);
      } else if (this.forced()) {
         return true;
      } else {
         boolean moved = Minecraft.getInstance().hasShiftDown() && this.originalValue();
         if (!moved) {
            moved = event.button() == 1 ? this.nextValue() : this.previousValue();
         }

         if (moved) {
            this.host().refresh();
         }

         ScreenDraw.clickSound();
         return true;
      }
   }

   public boolean keyPressed(KeyEvent event) {
      if (!event.isConfirmation()) {
         return false;
      } else if (this.forced()) {
         return true;
      } else {
         boolean moved;
         if (event.hasControlDown()) {
            moved = this.originalValue();
         } else if (event.hasShiftDown()) {
            moved = this.previousValue();
         } else {
            moved = this.nextValue();
         }

         if (moved) {
            this.host().refresh();
         }

         ScreenDraw.clickSound();
         return true;
      }
   }
}
