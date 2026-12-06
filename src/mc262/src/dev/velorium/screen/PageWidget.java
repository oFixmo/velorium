package dev.velorium.screen;

import java.util.Optional;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratableEntry.NarrationPriority;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public abstract class PageWidget implements GuiEventListener, NarratableEntry {
   private ScreenRectangle bounds = ScreenRectangle.empty();
   private boolean focused;

   public void init(ScreenHost host) {
   }

   public final void place(ScreenRectangle bounds) {
      this.bounds = bounds;
   }

   protected final ScreenRectangle bounds() {
      return this.bounds;
   }

   public abstract void draw(GuiGraphicsExtractor var1, int var2, int var3, boolean var4);

   public Optional<Component> commentTitle() {
      return Optional.empty();
   }

   public Optional<Component> commentBody() {
      return Optional.empty();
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

   protected Component narration() {
      return Component.empty();
   }

   public NarrationPriority narrationPriority() {
      return this.isFocused() ? NarrationPriority.FOCUSED : NarrationPriority.NONE;
   }

   public void updateNarration(NarrationElementOutput output) {
      Component said = this.narration();
      if (!said.getString().isEmpty()) {
         output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.button", new Object[]{said}));
      }
   }
}
