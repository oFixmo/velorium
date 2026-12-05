package dev.velorium.screen;

import dev.velorium.ScreenText;
import dev.velorium.pack.menu.MenuOption;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class ToggleWidget extends OptionWidget {
   private static final int VALUE_WIDTH = 28;
   private static final String ON = "on";
   private static final String OFF = "off";
   private final MenuOption option;
   private boolean value;
   private boolean applied;

   public ToggleWidget(MenuOption option) {
      this.option = option;
   }

   @Override
   public void init(ScreenHost host) {
      super.init(host);
      this.value = on(host.values().pending(this.option.name()));
      this.applied = on(host.values().applied(this.option.name()));
      this.setLabel(ScreenText.fromPack(host.lang().option(this.option.name())));
   }

   private static boolean on(String value) {
      return "on".equals(value);
   }

   @Override
   public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered) {
      this.measure(28);
      this.drawWithValue(graphics, hovered || this.isFocused());
      this.tryTooltip(graphics, mouseX, mouseY, hovered);
   }

   @Override
   protected String name() {
      return this.option.name();
   }

   @Override
   protected Component valueLabel() {
      MutableComponent text = CommonComponents.optionStatus(this.value).copy();
      return this.value == on(this.option.defaultValue()) ? text : text.withStyle(this.value ? ChatFormatting.GREEN : ChatFormatting.RED);
   }

   private void queue() {
      this.host().values().queue(this.option.name(), this.value ? "on" : "off");
   }

   @Override
   protected boolean nextValue() {
      this.value = !this.value;
      this.queue();
      return true;
   }

   @Override
   protected boolean previousValue() {
      return this.nextValue();
   }

   @Override
   protected boolean originalValue() {
      this.value = on(this.option.defaultValue());
      this.queue();
      return true;
   }

   @Override
   protected boolean modified() {
      return this.value != this.applied;
   }

   @Override
   protected Optional<String> comment() {
      return this.host().lang().optionComment(this.option.name());
   }
}
