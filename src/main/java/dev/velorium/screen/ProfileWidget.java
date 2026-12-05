package dev.velorium.screen;

import dev.velorium.ScreenText;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public final class ProfileWidget extends OptionWidget {
   private static final String NAME = "profile";
   private static final int LABEL_ROOM = 16;
   private static final Component LABEL = Component.translatable("options.velorium.profile");
   private static final Component CUSTOM = Component.translatable("options.velorium.profile_custom").withStyle(ChatFormatting.YELLOW);
   private final List<String> profiles;
   private Component profileLabel = CUSTOM;

   public ProfileWidget(List<String> profiles) {
      this.profiles = List.copyOf(profiles);
   }

   @Override
   public void init(ScreenHost host) {
      super.init(host);
      this.setLabel(LABEL.copy());
      String current = host.values().matchedProfile();
      this.profileLabel = (Component)(current.isEmpty() ? CUSTOM : ScreenText.fromPack(host.lang().profile(current)));
   }

   @Override
   public void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered) {
      this.measure(this.bounds().width() - (Minecraft.getInstance().font.width(LABEL) + 16));
      this.drawWithValue(graphics, hovered || this.isFocused());
   }

   @Override
   protected String name() {
      return "profile";
   }

   @Override
   protected Component valueLabel() {
      return this.profileLabel;
   }

   private boolean step(int by) {
      if (this.profiles.isEmpty()) {
         return false;
      } else {
         int index = this.profiles.indexOf(this.host().values().matchedProfile());
         int wanted = index < 0 ? (by < 0 ? this.profiles.size() - 1 : 0) : Math.floorMod(index + by, this.profiles.size());
         this.host().values().queueProfile(this.profiles.get(wanted));
         return true;
      }
   }

   @Override
   protected boolean nextValue() {
      return this.step(1);
   }

   @Override
   protected boolean previousValue() {
      return this.step(-1);
   }

   @Override
   protected boolean originalValue() {
      return false;
   }

   @Override
   protected boolean modified() {
      return false;
   }

   @Override
   protected Optional<String> comment() {
      return this.host().lang().profileComment();
   }
}
