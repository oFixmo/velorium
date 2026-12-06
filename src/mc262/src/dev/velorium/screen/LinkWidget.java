package dev.velorium.screen;

import dev.velorium.ScreenText;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenAxis;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

public final class LinkWidget extends PageWidget {
   private static final Component ARROW = Component.literal(">");
   private static final int WHITE = -1;
   private static final int TEXT_INSET = 7;
   private static final int ARROW_INSET = 9;
   private final String page;
   private final boolean resolved;
   @Nullable
   private ScreenHost host;
   private MutableComponent label = Component.empty();
   @Nullable
   private Component trimmedLabel;
   private boolean labelTrimmed;

   public LinkWidget(String page, boolean resolved) {
      this.page = page;
      this.resolved = resolved;
   }

   @Override
   public void init(ScreenHost host) {
      this.host = host;
      this.label = ScreenText.fromPack(host.lang().page(this.page));
      this.trimmedLabel = null;
   }

   private ScreenHost host() {
      if (this.host == null) {
         throw new IllegalStateException("the page was drawn before it was built");
      } else {
         return this.host;
      }
   }

   @Override
   public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered) {
      ScreenRectangle at = this.bounds();
      ScreenDraw.button(graphics, at.position().x(), at.position().y(), at.width(), at.height(), hovered || this.isFocused(), !this.resolved);
      Font font = Minecraft.getInstance().font;
      int room = at.width() - 9;
      if (font.width(this.label) > room) {
         this.labelTrimmed = true;
      }

      if (this.trimmedLabel == null) {
         this.trimmedLabel = ScreenDraw.shorten(font, this.label.copy(), room);
      }

      int width = font.width(this.trimmedLabel);
      int overrun = Math.max(width - (at.width() - 18), 0);
      graphics.text(font, this.trimmedLabel, at.getCenterInAxis(ScreenAxis.HORIZONTAL) - width / 2 - overrun / 2, at.position().y() + 7, -1);
      graphics.text(font, ARROW, at.right() - 9, at.position().y() + 7, -1);
      if (hovered && this.labelTrimmed) {
         this.host().onTop(() -> ScreenDraw.textPanel(font, graphics, this.label, mouseX + 2, mouseY - 16));
      }
   }

   private boolean open() {
      if (!this.resolved) {
         return true;
      } else {
         this.host().openPage(this.page);
         ScreenDraw.clickSound();
         return true;
      }
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      return event.button() == 1 ? this.open() : super.mouseClicked(event, doubleClick);
   }

   public boolean keyPressed(KeyEvent event) {
      return event.isConfirmation() && this.open();
   }

   @Override
   protected Component narration() {
      return this.label;
   }

   @Override
   public Optional<Component> commentTitle() {
      return Optional.of(this.label);
   }

   @Override
   public Optional<Component> commentBody() {
      return this.host().lang().pageComment(this.page).map(ScreenText::fromPack);
   }
}
