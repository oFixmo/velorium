package dev.velorium.screen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public final class WidgetRow {
   private static final int DEFAULT_SPACING = 1;
   private final Map<WidgetRow.Element, Integer> widths = new LinkedHashMap<>();
   private final int spacing;
   private int x;
   private int y;
   private int width;
   private int height;

   public WidgetRow(int spacing) {
      this.spacing = spacing;
   }

   public WidgetRow() {
      this(1);
   }

   public int width() {
      return this.width;
   }

   public WidgetRow add(WidgetRow.Element element, int width) {
      Integer had = this.widths.put(element, width);
      this.width = this.width + (width + this.spacing - (had == null ? 0 : had + this.spacing));
      return this;
   }

   public void setWidth(WidgetRow.Element element, int width) {
      if (this.widths.containsKey(element)) {
         this.add(element, width);
      }
   }

   public void draw(GuiGraphicsExtractor graphics, int x, int y, int height, int mouseX, int mouseY, float a, boolean rowHovered) {
      this.x = x;
      this.y = y;
      this.height = height;
      int at = x;

      for (Entry<WidgetRow.Element, Integer> held : this.widths.entrySet()) {
         int width = held.getValue();
         held.getKey().draw(graphics, at, y, width, height, mouseX, mouseY, a, rowHovered && this.over(at, width, mouseX, mouseY));
         at += width + this.spacing;
      }
   }

   public void drawRightAligned(GuiGraphicsExtractor graphics, int x, int y, int height, int mouseX, int mouseY, float a, boolean rowHovered) {
      this.draw(graphics, x - this.width, y, height, mouseX, mouseY, a, rowHovered);
   }

   private boolean over(int sectionX, int sectionWidth, double mouseX, double mouseY) {
      return mouseX > sectionX && mouseX < sectionX + sectionWidth && mouseY > this.y && mouseY < this.y + this.height;
   }

   private Optional<WidgetRow.Element> hovered(double mouseX, double mouseY) {
      int at = this.x;

      for (Entry<WidgetRow.Element, Integer> held : this.widths.entrySet()) {
         int width = held.getValue();
         if (this.over(at, width, mouseX, mouseY)) {
            return Optional.of(held.getKey());
         }

         at += width + this.spacing;
      }

      return Optional.empty();
   }

   private Optional<WidgetRow.Element> focused() {
      return this.widths.keySet().stream().filter(WidgetRow.Element::isFocused).findFirst();
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      return this.hovered(event.x(), event.y()).map(element -> element.mouseClicked(event, doubleClick)).orElse(false);
   }

   public boolean mouseReleased(MouseButtonEvent event) {
      return this.hovered(event.x(), event.y()).map(element -> element.mouseReleased(event)).orElse(false);
   }

   public boolean keyPressed(KeyEvent event) {
      return this.focused().map(element -> element.keyPressed(event)).orElse(false);
   }

   public List<? extends GuiEventListener> children() {
      return List.copyOf(new ArrayList<>(this.widths.keySet()));
   }

   public abstract static class Element implements GuiEventListener {
      public boolean disabled;
      private boolean hovered;
      private boolean focused;
      private ScreenRectangle bounds = ScreenRectangle.empty();

      public void draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int mouseX, int mouseY, float a, boolean hovered) {
         this.bounds = new ScreenRectangle(x, y, width, height);
         this.hovered = hovered;
         ScreenDraw.button(graphics, x, y, width, height, this.hovered || this.isFocused(), this.disabled);
         this.drawLabel(graphics, x, y, width, height, mouseX, mouseY, a, this.hovered);
      }

      public abstract void drawLabel(GuiGraphicsExtractor var1, int var2, int var3, int var4, int var5, int var6, int var7, float var8, boolean var9);

      public boolean isHovered() {
         return this.hovered;
      }

      public boolean isFocused() {
         return this.focused;
      }

      public void setFocused(boolean focused) {
         this.focused = focused;
      }

      @Nullable
      public ComponentPath nextFocusPath(FocusNavigationEvent event) {
         return this.isFocused() ? null : ComponentPath.leaf(this);
      }

      public ScreenRectangle getRectangle() {
         return this.bounds;
      }
   }

   public static final class IconElement extends WidgetRow.Pressable<WidgetRow.IconElement> {
      private final ScreenDraw.Icon icon;
      private final ScreenDraw.Icon lit;

      public IconElement(ScreenDraw.Icon icon, ScreenDraw.Icon lit, Function<WidgetRow.IconElement, Boolean> onClick) {
         super(onClick);
         this.icon = icon;
         this.lit = lit;
      }

      public IconElement(ScreenDraw.Icon icon, Function<WidgetRow.IconElement, Boolean> onClick) {
         this(icon, icon, onClick);
      }

      @Override
      public void drawLabel(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int mouseX, int mouseY, float a, boolean hovered) {
         ScreenDraw.Icon drawn = this.disabled || !hovered && !this.isFocused() ? this.icon : this.lit;
         int iconX = x + (width - drawn.width()) / 2;
         int iconY = y + (height - drawn.height()) / 2;
         drawn.draw(graphics, iconX, iconY);
      }
   }

   public abstract static class Pressable<T extends WidgetRow.Pressable<T>> extends WidgetRow.Element {
      private final Function<T, Boolean> onClick;

      protected Pressable(Function<T, Boolean> onClick) {
         this.onClick = onClick;
      }

      private boolean press() {
         return this.onClick.apply((T)this);
      }

      public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
         if (this.disabled) {
            return false;
         } else {
            return event.button() == 1 ? this.press() : super.mouseClicked(event, doubleClick);
         }
      }

      public boolean keyPressed(KeyEvent event) {
         return event.isConfirmation() && this.press();
      }
   }

   public static final class TextElement extends WidgetRow.Pressable<WidgetRow.TextElement> {
      private static final int LINE = 8;
      private final Font font;
      private Component text;

      public TextElement(Component text, Function<WidgetRow.TextElement, Boolean> onClick) {
         super(onClick);
         this.font = Minecraft.getInstance().font;
         this.text = text;
      }

      public void setText(Component text) {
         this.text = text;
      }

      public Component text() {
         return this.text;
      }

      @Override
      public void drawLabel(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int mouseX, int mouseY, float a, boolean hovered) {
         int textX = x + (width - this.font.width(this.text)) / 2;
         int textY = y + (height - 8) / 2;
         graphics.text(this.font, this.text, textX, textY, -1);
      }
   }
}
