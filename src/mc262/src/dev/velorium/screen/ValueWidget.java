package dev.velorium.screen;

import dev.velorium.ScreenText;
import dev.velorium.pack.menu.MenuOption;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public class ValueWidget extends OptionWidget {
   private static final int VALUE_BLUE = -10057473;
   protected final MenuOption option;
   protected int index;
   private String applied = "";

   public ValueWidget(MenuOption option) {
      this.option = option;
   }

   @Override
   public void init(ScreenHost host) {
      super.init(host);
      this.index = this.option.indexOf(host.values().pending(this.option.name()));
      this.applied = host.values().applied(this.option.name());
      this.setLabel(ScreenText.fromPack(host.lang().option(this.option.name())));
   }

   @Override
   public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered) {
      this.measure(0);
      this.drawWithValue(graphics, hovered || this.isFocused());
      if (this.usedKeyboard) {
         this.tryTooltip(graphics, this.bounds().right(), this.bounds().position().y(), hovered);
      } else {
         this.tryTooltip(graphics, mouseX, mouseY, hovered);
      }
   }

   @Override
   protected String name() {
      return this.option.name();
   }

   protected final String value() {
      return this.option.at(this.index);
   }

   @Override
   protected Component valueLabel() {
      return ScreenText.fromPack(this.host().lang().value(this.option.name(), this.value())).withColor(-10057473);
   }

   protected final void queue() {
      this.host().values().queue(this.option.name(), this.value());
   }

   private void step(int by) {
      this.index = Math.floorMod(this.index + by, Math.max(1, this.option.size()));
      this.queue();
   }

   @Override
   protected boolean nextValue() {
      this.step(1);
      return true;
   }

   @Override
   protected boolean previousValue() {
      this.step(-1);
      return true;
   }

   @Override
   protected boolean originalValue() {
      this.index = this.option.indexOf(this.option.defaultValue());
      this.queue();
      return true;
   }

   @Override
   protected boolean modified() {
      return !this.applied.equals(this.value());
   }

   @Override
   protected Optional<String> comment() {
      return this.host().lang().optionComment(this.option.name());
   }
}
