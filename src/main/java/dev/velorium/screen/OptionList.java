package dev.velorium.screen;

import dev.velorium.ScreenText;
import dev.velorium.Velorium;
import dev.velorium.pack.menu.MenuOption;
import dev.velorium.pack.menu.MenuPage;
import dev.velorium.pack.menu.MenuSlot;
import dev.velorium.pack.menu.PackMenu;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ContainerObjectSelectionList.Entry;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

public final class OptionList extends WidgetList<OptionList.BaseEntry> {
   private static final int ROW_HEIGHT = 24;
   private static final int ROW_WIDTH = 400;
   private static final int ROW_MARGIN = 12;
   private static final Identifier IN_WORLD_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/inworld_menu_background.png");
   private final ScreenHost host;
   private final List<PageWidget> cells = new ArrayList<>();

   public OptionList(ScreenHost host, Minecraft minecraft, int width, int height, int top) {
      super(minecraft, width, height, top + 4, 24);
      this.host = host;
   }

   public int getRowWidth() {
      return Math.min(400, this.width - 12);
   }

   protected void extractListBackground(GuiGraphicsExtractor graphics) {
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

   protected void extractListSeparators(GuiGraphicsExtractor graphics) {
   }

   public void show(PackMenu menu, String pageName) {
      this.clearEntries();
      this.setScrollAmount(0.0);
      this.cells.clear();
      boolean sub = !pageName.isEmpty();
      MenuPage page = sub ? menu.page(pageName).orElseGet(menu::main) : menu.main();
      Component heading = sub ? ScreenText.fromPack(this.host.lang().page(pageName)) : ScreenText.fromPack(menu.packName()).withStyle(ChatFormatting.BOLD);
      this.addEntry(new OptionList.HeaderEntry(this.host, heading, sub));
      this.addCells(page.columns(), page.slots(), menu.profileNames());
   }

   public void refresh() {
      this.cells.forEach(cell -> cell.init(this.host));
   }

   private void addCells(int columns, List<MenuSlot> slots, List<String> profiles) {
      List<PageWidget> row = new ArrayList<>();

      for (MenuSlot slot : slots) {
         PageWidget cell = this.cellFor(slot, profiles);
         cell.init(this.host);
         this.cells.add(cell);
         row.add(cell);
         if (row.size() >= columns) {
            this.addEntry(new OptionList.RowEntry(this.host, row));
            row = new ArrayList<>();
         }
      }

      if (!row.isEmpty()) {
         while (row.size() < columns) {
            row.add(new BlankWidget());
         }

         this.addEntry(new OptionList.RowEntry(this.host, row));
      }
   }

   private PageWidget cellFor(MenuSlot slot, List<String> profiles) {
      Objects.requireNonNull(slot);
      Object var3 = slot;

      while (true) {
         Object var17;
         switch (var3) {
            case MenuSlot.Blank var22:
               var17 = new BlankWidget();
               break;
            case MenuSlot.Link(String var14, boolean var21):
               boolean var15 = var21;
               if (false) {
                  byte var4 = 2;
                  continue;
               }

               var17 = new LinkWidget(var14, var15);
               break;
            case MenuSlot.Profiles var23:
               var17 = new ProfileWidget(profiles);
               break;
            case MenuSlot.Option(MenuOption var16):
               MenuOption var10 = var16;
               switch (var10.form()) {
                  case TOGGLE:
                     return new ToggleWidget(var10);
                  case CYCLE:
                  case FIXED:
                     return (PageWidget)(var10.slider() ? new SliderWidget(var10) : new ValueWidget(var10));
                  default:
                     throw new MatchException(null, null);
               }
            default:
               throw new MatchException(null, null);
         }

         return (PageWidget)var17;
      }
   }

   public abstract static class BaseEntry extends Entry<OptionList.BaseEntry> {
      protected BaseEntry() {
      }
   }

   public static final class HeaderEntry extends OptionList.BaseEntry {
      private static final Component BACK = Component.literal("< ").append(CommonComponents.GUI_BACK.copy().withStyle(ChatFormatting.ITALIC));
      private static final MutableComponent RESET = Component.translatable("options.velorium.reset").withStyle(ChatFormatting.YELLOW);
      private static final MutableComponent RESET_TOOLTIP = Component.translatable("options.velorium.reset_tooltip").withStyle(ChatFormatting.RED);
      private static final MutableComponent IMPORT_TOOLTIP = Component.translatable("options.velorium.import_tooltip")
         .withStyle(style -> style.withColor(TextColor.fromRgb(-11688193)));
      private static final MutableComponent EXPORT_TOOLTIP = Component.translatable("options.velorium.export_tooltip")
         .withStyle(style -> style.withColor(TextColor.fromRgb(-230083)));
      private static final int MIN_BUTTON_WIDTH = 42;
      private static final int BUTTON_HEIGHT = 16;
      private static final int ICON_BUTTON_WIDTH = 15;
      private static final int DIVIDER = 1723776702;
      private final ScreenHost host;
      private final Component heading;
      @Nullable
      private final WidgetRow backRow;
      private final WidgetRow tools = new WidgetRow();
      private final WidgetRow.TextElement reset;
      private final WidgetRow.IconElement importButton;
      private final WidgetRow.IconElement exportButton;

      HeaderEntry(ScreenHost host, Component heading, boolean hasBack) {
         this.host = host;
         this.heading = heading;
         Font font = Minecraft.getInstance().font;
         this.backRow = hasBack ? new WidgetRow().add(new WidgetRow.TextElement(BACK, var1x -> this.back()), Math.max(42, font.width(BACK) + 8)) : null;
         this.reset = new WidgetRow.TextElement(RESET, var1x -> this.reset());
         this.importButton = new WidgetRow.IconElement(ScreenDraw.Icon.IMPORT, ScreenDraw.Icon.IMPORT_LIT, var1x -> this.importSettings());
         this.exportButton = new WidgetRow.IconElement(ScreenDraw.Icon.EXPORT, ScreenDraw.Icon.EXPORT_LIT, var1x -> this.exportSettings());
         this.tools.add(this.importButton, 15).add(this.exportButton, 15).add(this.reset, Math.max(42, font.width(RESET) + 8));
      }

      public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
         int x = this.getX();
         int y = this.getY();
         int width = this.getWidth();
         int bottom = y + this.getHeight();
         graphics.fill(x - 3, bottom - 2, x + width, bottom - 1, 1723776702);
         graphics.textRenderer().acceptScrolling(this.heading, x + width / 2, x + 5, x + width - 10 - this.tools.width(), y + 5, y + 15);
         if (this.backRow != null) {
            this.backRow.draw(graphics, x, y, 16, mouseX, mouseY, a, hovered);
         }

         this.tools.drawRightAligned(graphics, x + width - 3, y, 16, mouseX, mouseY, a, hovered);
         Font font = Minecraft.getInstance().font;
         this.tooltip(graphics, font, this.reset, RESET_TOOLTIP);
         this.tooltip(graphics, font, this.importButton, IMPORT_TOOLTIP);
         this.tooltip(graphics, font, this.exportButton, EXPORT_TOOLTIP);
      }

      private void tooltip(GuiGraphicsExtractor graphics, Font font, WidgetRow.Element element, Component text) {
         if (element.isHovered() || element.isFocused()) {
            ScreenRectangle at = element.getRectangle();
            this.host.onTop(() -> ScreenDraw.textPanel(font, graphics, text, at.right() - (font.width(text) + 10), at.position().y() - 16));
         }
      }

      private boolean back() {
         this.host.back();
         ScreenDraw.clickSound();
         return true;
      }

      private boolean reset() {
         ScreenDraw.clickSound();
         this.host.resetSettings();
         return true;
      }

      private boolean importSettings() {
         ScreenDraw.clickSound();
         if (!this.canOpenDialog()) {
            return false;
         } else {
            Minecraft minecraft = Minecraft.getInstance();
            Screen asking = minecraft.gui.screen();
            Path origin = this.host.settingsFile();
            FileDialog.choose(FileDialog.Kind.OPEN, "Import Shader Settings from File", origin).whenComplete((chosen, failed) -> {
               if (failed != null) {
                  Velorium.logger().error("Velorium could not open the import dialog", failed);
               } else {
                  chosen.ifPresent(file -> minecraft.execute(() -> {
                     if (minecraft.gui.screen() == asking) {
                        this.host.importSettings(file);
                     }
                  }));
               }
            });
            return true;
         }
      }

      private boolean exportSettings() {
         ScreenDraw.clickSound();
         if (!this.canOpenDialog()) {
            return false;
         } else {
            Path origin = this.host.settingsFile();
            FileDialog.choose(FileDialog.Kind.SAVE, "Export Shader Settings to File", origin).whenComplete((chosen, failed) -> {
               if (failed != null) {
                  Velorium.logger().error("Velorium could not open the export dialog", failed);
               } else {
                  chosen.ifPresent(target -> copySettings(origin, target));
               }
            });
            return true;
         }
      }

      private static void copySettings(Path origin, Path target) {
         Properties settings = new Properties();
         if (Files.exists(origin)) {
            try (InputStream in = Files.newInputStream(origin)) {
               settings.load(in);
            } catch (IOException var9) {
               Velorium.logger().error("Velorium could not read {}", origin, var9);
               return;
            }
         }

         try (OutputStream out = Files.newOutputStream(target)) {
            settings.store(out, null);
         } catch (IOException var11) {
            Velorium.logger().error("Velorium could not write {}", target, var11);
         }
      }

      private boolean canOpenDialog() {
         if (!Desktop.fullscreen()) {
            return true;
         } else {
            this.host.announce(Component.translatable("options.velorium.fullscreen").withStyle(new ChatFormatting[]{ChatFormatting.RED, ChatFormatting.BOLD}));
            return false;
         }
      }

      public List<? extends GuiEventListener> children() {
         List<GuiEventListener> children = new ArrayList<>(this.tools.children());
         if (this.backRow != null) {
            children.addAll(this.backRow.children());
         }

         return children;
      }

      public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
         boolean wentBack = this.backRow != null && this.backRow.mouseClicked(event, doubleClick);
         return wentBack || this.tools.mouseClicked(event, doubleClick);
      }

      public boolean keyPressed(KeyEvent event) {
         return this.backRow != null && this.backRow.keyPressed(event) ? true : this.tools.keyPressed(event);
      }

      public List<? extends NarratableEntry> narratables() {
         return List.of();
      }
   }

   public static final class RowEntry extends OptionList.BaseEntry {
      private static final int CELL_GAP = 2;
      private static final int ROW_TRIM = 3;
      private final ScreenHost host;
      private final List<PageWidget> cells;
      private int lastWidth = 1;
      private int lastX;

      RowEntry(ScreenHost host, List<PageWidget> cells) {
         this.host = host;
         this.cells = List.copyOf(cells);
      }

      public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
         this.lastWidth = Math.max(1, this.getContentWidth());
         this.lastX = this.getContentX();
         int room = this.getContentWidth() - 2 * (this.cells.size() - 1) - 3;
         float each = (float)room / this.cells.size();

         for (int i = 0; i < this.cells.size(); i++) {
            PageWidget cell = this.cells.get(i);
            boolean under = hovered && this.under(mouseX) == i || this.getFocused() == cell;
            cell.place(new ScreenRectangle(this.getContentX() + (int)((each + 2.0F) * i), this.getContentY(), (int)each, this.getContentHeight() + 2));
            cell.draw(graphics, mouseX, mouseY, under);
            this.host.hovered(cell, under);
         }
      }

      private int under(int mouseX) {
         float across = (float)Mth.clamp(mouseX - this.lastX, 0, this.lastWidth) / this.lastWidth;
         return Mth.clamp((int)Math.floor(this.cells.size() * across), 0, this.cells.size() - 1);
      }

      public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
         return this.cells.get(this.under((int)event.x())).mouseClicked(event, doubleClick);
      }

      public boolean mouseReleased(MouseButtonEvent event) {
         return this.cells.get(this.under((int)event.x())).mouseReleased(event);
      }

      public List<? extends GuiEventListener> children() {
         return this.cells;
      }

      public List<? extends NarratableEntry> narratables() {
         return this.cells;
      }
   }
}
