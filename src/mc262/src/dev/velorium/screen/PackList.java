package dev.velorium.screen;

import dev.velorium.Velorium;
import dev.velorium.pack.load.PackLoader;
import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

public final class PackList extends AbstractSelectionList<PackList.BaseEntry> {
   private static final Component DROP_LABEL = Component.translatable("options.velorium.pack_drop")
      .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.GRAY});
   private static final Identifier IN_WORLD_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/inworld_menu_background.png");
   private static final float INVISIBLE = 0.02F;
   private static final float FAINTEST = 0.01F;
   private static final URI CURSEFORGE_PACKS = URI.create("https://www.curseforge.com/minecraft/search?class=shaders");
   private static final URI MODRINTH_PACKS = URI.create("https://modrinth.com/shaders");
   private static final int ROW_HEIGHT = 20;
   private static final int SCROLLBAR_INSET = 6;
   private static final int ROW_WIDTH = 308;
   private static final int ROW_MARGIN = 50;
   private static final int ROW_NUDGE = 2;
   private static final int TEXT_HEIGHT = 11;
   private static final int WHITE = -1;
   private static final int LABEL_GREY = -4013374;
   private static final int APPLIED_YELLOW = -46004;
   private static final int DISABLED_GREY = -6118750;
   private final PackHost host;
   private final Path gameDirectory;
   private final PackList.ToggleEntry toggleRow;
   @Nullable
   private final WatchService watcher;
   @Nullable
   private final WatchKey key;
   private boolean watching;
   private PackList.@Nullable PackEntry applied;

   public PackList(PackHost host, Minecraft minecraft, Path gameDirectory, String chosen, boolean shadersEnabled, int width, int height, int top) {
      super(minecraft, width, height, top + 4, 20);
      this.host = host;
      this.gameDirectory = gameDirectory;
      this.toggleRow = new PackList.ToggleEntry(this, shadersEnabled);
      WatchService service = null;
      WatchKey registered = null;

      try {
         service = FileSystems.getDefault().newWatchService();
         registered = PackLoader.directory(gameDirectory)
            .register(service, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
         this.watching = true;
      } catch (RuntimeException | IOException var12) {
         Velorium.logger().warn("Velorium could not watch {} for new packs", PackLoader.directory(gameDirectory), var12);
         this.watching = false;
      }

      this.watcher = service;
      this.key = registered;
      this.refresh(chosen);
   }

   protected int scrollBarX() {
      return this.width - 6;
   }

   protected void updateWidgetNarration(NarrationElementOutput output) {
   }

   public int getRowWidth() {
      return Math.min(308, this.width - 50);
   }

   public int getRowTop(int row) {
      return super.getRowTop(row) + 2;
   }

   public boolean keyPressed(KeyEvent event) {
      return event.isUp() && this.getFocused() == this.children().getFirst() ? true : super.keyPressed(event);
   }

   public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
      if (this.watching && this.key != null) {
         for (WatchEvent<?> event : this.key.pollEvents()) {
            if (event.kind() != StandardWatchEventKinds.OVERFLOW) {
               this.refresh(this.chosenName());
               break;
            }
         }

         this.watching = this.key.reset();
      }

      super.extractWidgetRenderState(graphics, mouseX, mouseY, a);
   }

   public void close() throws IOException {
      if (this.key != null) {
         this.key.cancel();
      }

      if (this.watcher != null) {
         this.watcher.close();
      }
   }

   protected void extractListBackground(GuiGraphicsExtractor graphics) {
      float alpha = this.host.listAlpha();
      if (!(alpha < 0.02F)) {
         Identifier texture = this.minecraft.level == null ? Screen.MENU_BACKGROUND : IN_WORLD_BACKGROUND;
         graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            texture,
            this.getX(),
            this.getY(),
            this.getRight(),
            this.getBottom() + (int)this.scrollAmount(),
            this.getWidth(),
            this.getHeight(),
            32,
            32
         );
      }
   }

   protected void extractListSeparators(GuiGraphicsExtractor graphics) {
      float alpha = this.host.listAlpha();
      if (!(alpha < 0.02F)) {
         int tint = ARGB.colorFromFloat(Math.max(alpha, 0.01F), 1.0F, 1.0F, 1.0F);
         boolean inWorld = this.minecraft.level != null;
         Identifier header = inWorld ? Screen.INWORLD_HEADER_SEPARATOR : Screen.HEADER_SEPARATOR;
         Identifier footer = inWorld ? Screen.INWORLD_FOOTER_SEPARATOR : Screen.FOOTER_SEPARATOR;
         graphics.blit(RenderPipelines.GUI_TEXTURED, header, this.getX(), this.getY() - 2, 0.0F, 0.0F, this.getWidth(), 2, 32, 2, tint);
         graphics.blit(RenderPipelines.GUI_TEXTURED, footer, this.getX(), this.getBottom(), 0.0F, 0.0F, this.getWidth(), 2, 32, 2, tint);
      }
   }

   public void refresh(String chosen) {
      this.clearEntries();

      List<Path> packs;
      try {
         packs = PackLoader.candidates(this.gameDirectory);
      } catch (RuntimeException | IOException var8) {
         Velorium.logger().error("Velorium could not list {}", PackLoader.directory(this.gameDirectory), var8);
         this.addEntry(this.toggleRow);
         this.toggleRow.packsPresent = false;
         this.addEntry(new PackList.LabelEntry(Component.literal("Your shader pack folder could not be read. See the log.").withStyle(ChatFormatting.RED)));
         return;
      }

      this.addEntry(this.toggleRow);
      this.toggleRow.packsPresent = !packs.isEmpty();
      if (packs.isEmpty()) {
         this.addEntry(new PackList.PinnedEntry(Component.literal("Download Shaders from CurseForge"), () -> this.openPackSite(CURSEFORGE_PACKS)));
         this.addEntry(new PackList.PinnedEntry(Component.literal("Download Shaders from Modrinth"), () -> this.openPackSite(MODRINTH_PACKS)));
      }

      PackList.PackEntry selected = null;

      for (Path pack : packs) {
         String name = pack.getFileName().toString();
         PackList.PackEntry entry = new PackList.PackEntry(this, name);
         this.addEntry(entry);
         if (name.equals(chosen)) {
            selected = entry;
         }
      }

      if (selected != null) {
         this.setSelected(selected);
         this.setFocused(selected);
         this.centerScrollOn(selected);
         this.applied = selected;
      }

      this.addEntry(new PackList.LabelEntry(DROP_LABEL));
   }

   public String chosenName() {
      return this.getSelected() instanceof PackList.PackEntry entry ? entry.packName : "";
   }

   public boolean shadersEnabled() {
      return this.toggleRow.shadersEnabled;
   }

   public boolean packsPresent() {
      return this.toggleRow.packsPresent;
   }

   public void markSelectedApplied() {
      this.applied = this.getSelected() instanceof PackList.PackEntry entry ? entry : null;
   }

   public void select(String name) {
      for (PackList.BaseEntry entry : this.children()) {
         if (entry instanceof PackList.PackEntry pack && pack.packName.equals(name)) {
            this.setSelected(entry);
            return;
         }
      }
   }

   private void openPackSite(URI address) {
      ConfirmLinkScreen.confirmLinkNow(this.minecraft.gui.screen(), address, true);
   }

   public abstract static class BaseEntry extends Entry<PackList.BaseEntry> {
      protected BaseEntry() {
      }
   }

   public static final class LabelEntry extends PackList.BaseEntry {
      private final Component label;

      LabelEntry(Component label) {
         this.label = label;
      }

      public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
         graphics.centeredText(
            Minecraft.getInstance().font,
            this.label,
            this.getContentX() + this.getContentWidth() / 2 - 2,
            this.getContentY() + (this.getContentHeight() - 11) / 2,
            -4013374
         );
      }
   }

   public static final class PackEntry extends PackList.BaseEntry {
      private final PackList list;
      private final String packName;
      private ScreenRectangle bounds = ScreenRectangle.empty();

      PackEntry(PackList list, String packName) {
         this.list = list;
         this.packName = packName;
      }

      public String packName() {
         return this.packName;
      }

      @Override
      public ScreenRectangle getRectangle() {
         return this.bounds;
      }

      private boolean isApplied() {
         return this.list.applied == this;
      }

      private boolean isSelected() {
         return this.list.getSelected() == this;
      }

      public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
         int x = this.getContentX();
         int y = this.getContentY();
         int width = this.getContentWidth();
         int height = this.getContentHeight();
         this.bounds = new ScreenRectangle(x, y, width, height);
         if (hovered) {
            ScreenDraw.button(graphics, x - 2, y - 2, width + 4, height + 4, true, false);
         }

         Font font = Minecraft.getInstance().font;
         boolean enabled = this.list.toggleRow.shadersEnabled;
         boolean under = this.isMouseOver(mouseX, mouseY);
         String name = this.packName;
         if (font.width(Component.literal(name).withStyle(ChatFormatting.BOLD)) > this.list.getRowWidth() - 3) {
            name = font.plainSubstrByWidth(name, this.list.getRowWidth() - 8) + "...";
         }

         MutableComponent text = Component.literal(name);
         if (under) {
            text = text.withStyle(ChatFormatting.BOLD);
         }

         int color = -1;
         if (enabled && this.isApplied()) {
            color = -46004;
         }

         if (!enabled && !under) {
            color = -6118750;
         }

         graphics.centeredText(font, text, x + width / 2 - 2, y + (height - 11) / 2, color);
      }

      private boolean press() {
         boolean did = false;
         if (!this.list.toggleRow.shadersEnabled) {
            this.list.toggleRow.setShadersEnabled(true);
            did = true;
         }

         if (!this.isSelected()) {
            this.list.setSelected(this);
            did = true;
         }

         this.list.host.packChosen();
         return did;
      }

      public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
         return event.button() == 1 && this.press();
      }

      public boolean keyPressed(KeyEvent event) {
         return event.isConfirmation() && this.press();
      }

      @Nullable
      public ComponentPath nextFocusPath(FocusNavigationEvent event) {
         return this.isFocused() ? null : ComponentPath.leaf(this);
      }

      @Override
      public boolean isFocused() {
         return this.list.getFocused() == this;
      }
   }

   public static final class PinnedEntry extends PackList.BaseEntry {
      private final Component label;
      private final Runnable action;

      PinnedEntry(Component label, Runnable action) {
         this.label = label;
         this.action = action;
      }

      public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
         int x = this.getContentX();
         int y = this.getContentY();
         int width = this.getContentWidth();
         int height = this.getContentHeight();
         ScreenDraw.button(graphics, x - 2, y - 2, width, height + 2, hovered, false);
         graphics.centeredText(Minecraft.getInstance().font, this.label, x + width / 2 - 2, y + (height - 11) / 2, -1);
      }

      private boolean press() {
         ScreenDraw.clickSound();
         this.action.run();
         return true;
      }

      public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
         return this.press();
      }

      public boolean keyPressed(KeyEvent event) {
         return event.isConfirmation() && this.press();
      }
   }

   public static final class ToggleEntry extends PackList.BaseEntry {
      private final PackList list;
      private boolean shadersEnabled;
      private boolean packsPresent = true;

      ToggleEntry(PackList list, boolean shadersEnabled) {
         this.list = list;
         this.shadersEnabled = shadersEnabled;
      }

      private void setShadersEnabled(boolean shadersEnabled) {
         this.shadersEnabled = shadersEnabled;
         this.list.host.shadersToggled();
      }

      public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
         int x = this.getContentX();
         int y = this.getContentY();
         int width = this.getContentWidth();
         int height = this.getContentHeight();
         ScreenDraw.button(graphics, x - 2, y - 2, width, height + 2, hovered, !this.packsPresent);
         graphics.centeredText(Minecraft.getInstance().font, this.label(), x + width / 2 - 2, y + (height - 11) / 2, -1);
      }

      private Component label() {
         return !this.packsPresent
            ? Component.translatable("options.velorium.shaders_none_present").withStyle(ChatFormatting.GRAY)
            : Component.translatable(this.shadersEnabled ? "options.velorium.shaders_enabled" : "options.velorium.shaders_disabled");
      }

      private boolean press() {
         if (!this.packsPresent) {
            return false;
         } else {
            this.setShadersEnabled(!this.shadersEnabled);
            ScreenDraw.clickSound();
            return true;
         }
      }

      public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
         return this.press();
      }

      public boolean keyPressed(KeyEvent event) {
         return event.isConfirmation() && this.press();
      }

      @Nullable
      public ComponentPath nextFocusPath(FocusNavigationEvent event) {
         return this.isFocused() ? null : ComponentPath.leaf(this);
      }

      @Override
      public boolean isFocused() {
         return this.list.getFocused() == this;
      }
   }
}
