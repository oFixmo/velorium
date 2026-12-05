package dev.velorium.screen;

import dev.velorium.Velorium;
import dev.velorium.pack.load.PackLoader;
import dev.velorium.pack.menu.MenuValues;
import dev.velorium.pack.source.PackLang;
import dev.velorium.render.PackChoice;
import dev.velorium.settings.PackFile;
import dev.velorium.settings.PackSession;
import dev.velorium.settings.SettingsFile;
import dev.velorium.uniform.Smoothed;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

public final class SettingsScreen extends Screen implements PackHost, ScreenHost {
   private static final int LIST_TOP = 32;
   private static final int FOOTER_ROOM = 94;
   private static final int BUTTON_WIDTH = 100;
   private static final int BUTTON_HEIGHT = 20;
   private static final int BUTTON_PITCH = 104;
   private static final int WIDE_BUTTON_WIDTH = 152;
   private static final int WIDE_BUTTON_PITCH = 78;
   private static final int EYE_SIZE = 20;
   private static final int EYE_V = 146;
   private static final int COMMENT_PANEL_WIDTH = 314;
   private static final int NOTIFICATION_TICKS = 100;
   private static final int COMMENT_DELAY = 10;
   private static final float BLUR_HALF_LIFE = 2.0F;
   private static final float LIST_HALF_LIFE = 1.0F;
   private static final float OPTIONS_BLUR = 0.1F;
   private static final int WHITE = -1;
   private static final Component SELECT_TITLE = Component.translatable("pack.velorium.select_title")
      .withStyle(new ChatFormatting[]{ChatFormatting.RED, ChatFormatting.ITALIC});
   private static final Component CONFIGURE_TITLE = Component.translatable("pack.velorium.configure_title")
      .withStyle(new ChatFormatting[]{ChatFormatting.RED, ChatFormatting.ITALIC});
   @Nullable
   private final Screen parent;
   private final Component nameLine;
   private final Deque<String> history = new ArrayDeque<>();
   private final List<Runnable> topLayer = new ArrayList<>();
   private final Smoothed blurFade = new Smoothed();
   private final Smoothed listFade = new Smoothed();
   @Nullable
   private PackList packList;
   @Nullable
   private OptionList optionList;
   @Nullable
   private PackSession session;
   @Nullable
   private MenuValues values;
   @Nullable
   private Button viewSwitch;
   @Nullable
   private Button folderButton;
   @Nullable
   private Button eyeButton;
   @Nullable
   private String error;
   @Nullable
   private Component notification;
   private int notificationTicks;
   @Nullable
   private PageWidget hoveredCell;
   private Optional<Component> commentTitle = Optional.empty();
   private List<FormattedCharSequence> commentBody = List.of();
   private int commentTicks;
   private String page = "";
   private boolean optionsOpen;
   private boolean previewing;
   private boolean guiHidden;
   private boolean dropChanges;
   private boolean started;
   private float blurAlpha;
   private float listAlpha;
   private long lastFrame;

   public SettingsScreen(@Nullable Screen parent) {
      super(Component.translatable("options.velorium.packs_title"));
      this.parent = parent;
      this.nameLine = Component.literal("Velorium " + Velorium.platform().modVersion()).withStyle(ChatFormatting.RED);
      this.adopt(PackChoice.session().orElse(null));
      this.optionsOpen = !PackChoice.opensOnPacks() && this.session != null;
   }

   protected void init() {
      int bottomCentre = this.width / 2 - 50;
      int topCentre = this.width / 2 - 76;
      int listTop = 36;
      int listHeight = Math.max(0, this.height - 94 - listTop);
      String chosen = this.packList == null ? PackChoice.askedFor().name() : this.packList.chosenName();
      boolean enabled = this.packList == null ? PackChoice.askedFor().enabled() : this.packList.shadersEnabled();
      this.closePackList();
      this.packList = new PackList(this, this.minecraft, this.gameDirectory(), chosen, enabled, this.width, listHeight, 32);
      PackSession loaded = this.session;
      if (loaded == null) {
         this.optionsOpen = false;
         this.optionList = null;
      } else {
         this.optionList = new OptionList(this, this.minecraft, this.width, listHeight, 32);
         this.optionList.show(loaded.menu(), this.page);
      }

      this.clearWidgets();
      if (!this.guiHidden) {
         this.addRenderableWidget(this.optionsOpen && this.optionList != null ? this.optionList : this.packList);
         this.addRenderableWidget(PanelButton.of(bottomCentre - 104, this.height - 27, 100, 20, CommonComponents.GUI_CANCEL, this::dropChangesAndClose));
         this.addRenderableWidget(PanelButton.of(bottomCentre, this.height - 27, 100, 20, Component.translatable("options.velorium.apply"), this::applyChanges));
         this.addRenderableWidget(PanelButton.of(bottomCentre + 104, this.height - 27, 100, 20, CommonComponents.GUI_DONE, this::onClose));
         this.folderButton = (Button)this.addRenderableWidget(
            PanelButton.of(topCentre - 78, this.height - 51, 152, 20, Component.translatable("options.velorium.folder"), this::openFolder)
         );
         this.viewSwitch = (Button)this.addRenderableWidget(PanelButton.of(topCentre + 78, this.height - 51, 152, 20, Component.empty(), this::switchView));
         this.refreshViewSwitch();
         if (this.minecraft.level != null) {
            this.addRenderableWidget(this.reload());
         }
      }

      if (this.minecraft.level != null) {
         this.eyeButton = (Button)this.addRenderableWidget(this.eye());
      } else {
         this.eyeButton = null;
      }

      this.hoveredCell = null;
      this.commentTicks = 0;
   }

   private Button reload() {
      return PanelButton.icon(this.besideRows(true), this.height - 39, 20, ScreenDraw.Icon.REFRESH, Component.translatable("options.velorium.reload"), () -> {
         this.error = null;
         this.reloadPack();
      });
   }

   private int besideRows(boolean onTheLeft) {
      float edge = this.width / 2.0F + (onTheLeft ? -154.0F : 154.0F);
      float free = onTheLeft ? edge : this.width - edge;
      if (free > 100.0F) {
         return onTheLeft ? 30 : this.width - 50;
      } else if (free < 20.0F) {
         return onTheLeft ? 0 : this.width - 20;
      } else {
         return (int)(onTheLeft ? free / 2.0F : edge + free / 2.0F) - 10;
      }
   }

   private Button eye() {
      int x = this.besideRows(false);
      Component label = Component.translatable(this.guiHidden ? "options.velorium.gui_show" : "options.velorium.gui_hide");
      Button button = TextureButton.of(x, this.height - 39, 20, 20, this.guiHidden ? 20 : 0, 146, 20, ScreenDraw.WIDGETS, label, this::toggleHidden);
      button.setTooltip(Tooltip.create(label));
      button.setTooltipDelay(Duration.ofSeconds(10L));
      return button;
   }

   protected void extractBlurredBackground(GuiGraphicsExtractor graphics) {
      float wanted = this.minecraft.options.getMenuBackgroundBlurriness();
      if (Math.min(wanted, this.blurAlpha) >= 1.0F) {
         graphics.blurBeforeThisStratum();
      }
   }

   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
      this.syncWithLoadedPack();
      this.advanceFades();
      this.started = true;
      if (this.guiHidden) {
         if (this.eyeButton != null) {
            this.eyeButton.extractRenderState(graphics, mouseX, mouseY, a);
         }
      } else {
         super.extractRenderState(graphics, mouseX, mouseY, a);
         graphics.centeredText(this.font, this.title, this.width / 2, 8, -46004);
         graphics.centeredText(this.font, this.subtitle(), this.width / 2, 21, -1);
         this.drawComment(graphics);
      }

      for (Runnable draw : this.topLayer) {
         draw.run();
      }

      this.topLayer.clear();
      Component note = this.engineNote();
      if (note.getString().isEmpty()) {
         graphics.text(this.font, this.nameLine, 2, this.height - 10, -1);
      } else {
         graphics.text(this.font, note, 2, this.height - 10, -1);
         graphics.text(this.font, this.nameLine, 2, this.height - 20, -1);
      }
   }

   private void advanceFades() {
      long now = Util.getMillis();
      float dt = this.lastFrame == 0L ? 0.0F : (float)(now - this.lastFrame) / 1000.0F;
      this.lastFrame = now;
      float blur;
      if (this.guiHidden) {
         blur = 0.0F;
      } else if (this.optionsOpen) {
         blur = 0.1F;
      } else {
         blur = this.minecraft.options.getMenuBackgroundBlurriness();
      }

      this.blurAlpha = this.blurFade.updateAndGet(blur, 2.0F, 2.0F, dt);
      float list = !this.guiHidden && !this.optionsOpen && this.started ? 1.0F : 0.0F;
      this.listAlpha = this.listFade.updateAndGet(list, 1.0F, 1.0F, dt);
   }

   private Component subtitle() {
      Component said = this.notification;
      if (said != null && this.notificationTicks > 0) {
         return said;
      } else {
         return this.optionsOpen ? CONFIGURE_TITLE : SELECT_TITLE;
      }
   }

   private Component engineNote() {
      String failed = this.error == null ? PackChoice.lastError().orElse(null) : this.error;
      if (failed != null) {
         return Component.translatable("options.velorium.error", new Object[]{failed}).withStyle(ChatFormatting.RED);
      } else if (this.session == null) {
         return Component.translatable(PackChoice.noPackWanted() ? "options.velorium.pack_off" : "options.velorium.no_pack").withStyle(ChatFormatting.GRAY);
      } else {
         MenuValues current = this.values;
         int forced = current == null ? 0 : current.forcedShown();
         if (forced > 0) {
            return Component.translatable("options.velorium.forced", new Object[]{forced}).withStyle(ChatFormatting.GOLD);
         } else {
            List<String> gone = PackChoice.removedPasses();
            return gone.isEmpty()
               ? Component.empty()
               : Component.translatable("options.velorium.removed", new Object[]{gone.size()}).withStyle(ChatFormatting.GRAY);
         }
      }
   }

   private void drawComment(GuiGraphicsExtractor graphics) {
      if (this.showingComment()) {
         int panelHeight = Math.max(50, 18 + this.commentBody.size() * 10);
         int x = this.width / 2 - 157;
         int y = this.height - (panelHeight + 4);
         ScreenDraw.panel(graphics, x, y, 314, panelHeight);
         graphics.text(this.font, this.commentTitle.orElse(Component.empty()), x + 4, y + 4, -1);

         for (int i = 0; i < this.commentBody.size(); i++) {
            graphics.text(this.font, this.commentBody.get(i), x + 4, y + 16 + i * 10, -1);
         }
      }
   }

   public void tick() {
      super.tick();
      if (this.notificationTicks > 0) {
         this.notificationTicks--;
      }

      if (this.hoveredCell == null) {
         this.commentTicks = 0;
      } else {
         this.commentTicks++;
      }
   }

   public boolean keyPressed(KeyEvent event) {
      if (event.isEscape()) {
         if (this.guiHidden) {
            this.toggleHidden();
            return true;
         }

         if (!this.history.isEmpty()) {
            this.back();
            return true;
         }

         if (this.optionsOpen) {
            this.optionsOpen = false;
            this.rebuildWidgets();
            return true;
         }
      } else if (event.isCycleFocus()) {
         PackList list = this.packList;
         if (!this.optionsOpen && list != null) {
            list.keyPressed(new KeyEvent(40, 0, 0));
         }

         this.switchView();
         this.setFocused(null);
      } else if (event.key() == 58 && this.minecraft.level != null) {
         this.toggleHidden();
         return true;
      }

      return this.guiHidden || super.keyPressed(event);
   }

   private void toggleHidden() {
      this.guiHidden = !this.guiHidden;
      this.rebuildWidgets();
   }

   private void switchView() {
      this.optionsOpen = !this.optionsOpen;
      if (this.optionsOpen) {
         this.previewChosen();
      }

      this.rebuildWidgets();
   }

   private void previewChosen() {
      PackList list = this.packList;
      if (list != null) {
         String chosen = list.chosenName();
         PackSession loaded = PackChoice.session().orElse(null);
         if (chosen.isEmpty() || loaded != null && chosen.equals(loaded.packFileName())) {
            this.previewing = false;
            if (loaded != null) {
               this.adopt(loaded);
            }
         } else {
            try {
               Path path = PackLoader.directory(this.gameDirectory()).resolve(chosen);
               PackSession preview = PackSession.read(this.gameDirectory(), path, this.minecraft == null ? "en_us" : this.minecraft.options.languageCode);
               if (preview.menu().main().slots().isEmpty()) {
                  this.announce(Component.translatable("options.velorium.no_settings", new Object[]{preview.packFileName()}));
                  this.giveUp(loaded);
                  return;
               }

               this.previewing = true;
               this.adopt(preview);
               this.error = null;
            } catch (RuntimeException | IOException var6) {
               this.error = String.valueOf(var6.getMessage());
               Velorium.logger().error("Velorium could not read {} to show its settings", chosen, var6);
               this.giveUp(loaded);
            }
         }
      }
   }

   private void giveUp(@Nullable PackSession loaded) {
      this.optionsOpen = false;
      this.previewing = false;
      this.adopt(loaded);
   }

   private void refreshViewSwitch() {
      Button button = this.viewSwitch;
      if (button != null) {
         button.setMessage(Component.translatable(this.optionsOpen ? "options.velorium.packs" : "options.velorium.title"));
         PackList list = this.packList;
         PackSession shown = this.session;
         String chosen = list == null ? "" : list.chosenName();
         boolean unread = !chosen.isEmpty() && (shown == null || !chosen.equals(shown.packFileName()));
         boolean laysSomethingOut = shown != null && !shown.menu().main().slots().isEmpty();
         boolean anythingToConfigure = (list == null || list.shadersEnabled()) && (unread || laysSomethingOut);
         button.active = this.optionsOpen || anythingToConfigure;
         button.setTooltip(button.active ? null : Tooltip.create(this.nothingToConfigure()));
      }
   }

   private Component nothingToConfigure() {
      PackList list = this.packList;
      if (list != null && !list.shadersEnabled()) {
         return Component.translatable("options.velorium.shaders_disabled");
      } else {
         PackSession shown = this.session;
         return (Component)(shown != null ? Component.translatable("options.velorium.no_settings", new Object[]{shown.packFileName()}) : noPackReason());
      }
   }

   private static Component noPackReason() {
      return PackChoice.packMissing()
         ? Component.translatable("options.velorium.pack_missing", new Object[]{PackChoice.askedFor().name()})
         : Component.translatable(PackChoice.noPackWanted() ? "options.velorium.pack_off" : "options.velorium.no_pack");
   }

   @Override
   public float listAlpha() {
      return this.listAlpha;
   }

   public int blurRadius() {
      return (int)this.blurAlpha;
   }

   @Override
   public void shadersToggled() {
      this.refreshViewSwitch();
   }

   @Override
   public void packChosen() {
      this.setFocused(this.folderButton);
      PackList list = this.packList;
      PackSession shown = this.session;
      if (this.previewing && list != null && shown != null && !list.chosenName().equals(shown.packFileName())) {
         this.giveUp(PackChoice.session().orElse(null));
      }

      this.refreshViewSwitch();
   }

   @Override
   public MenuValues values() {
      return Objects.requireNonNull(this.values, "no pack is loaded");
   }

   @Override
   public PackLang lang() {
      PackSession loaded = this.session;
      return loaded == null ? PackLang.empty() : loaded.menu().lang();
   }

   @Override
   public void refresh() {
      if (this.optionList != null) {
         this.optionList.refresh();
      }
   }

   @Override
   public void openPage(String name) {
      this.history.push(this.page);
      this.page = name;
      this.showPage();
   }

   @Override
   public void back() {
      this.page = this.history.isEmpty() ? "" : this.history.pop();
      this.showPage();
   }

   private void showPage() {
      PackSession loaded = this.session;
      if (this.optionList != null && loaded != null) {
         this.optionList.show(loaded.menu(), this.page);
      }
   }

   @Override
   public boolean showingComment() {
      return this.commentTicks > 10 && this.commentTitle.isPresent() && !this.commentBody.isEmpty();
   }

   @Override
   public void hovered(PageWidget widget, boolean hovered) {
      if (hovered && widget != this.hoveredCell) {
         this.hoveredCell = widget;
         this.commentTitle = widget.commentTitle();
         this.commentBody = widget.commentBody().map(this::wrapComment).orElse(List.of());
         this.commentTicks = 0;
      } else if (!hovered && widget == this.hoveredCell) {
         this.hoveredCell = null;
         this.commentTitle = Optional.empty();
         this.commentBody = List.of();
         this.commentTicks = 0;
      }
   }

   private List<FormattedCharSequence> wrapComment(Component comment) {
      String text = comment.getString();
      if (text.endsWith(".")) {
         text = text.substring(0, text.length() - 1);
      }

      List<FormattedCharSequence> lines = new ArrayList<>();

      for (String sentence : Arrays.stream(text.split("\\. [ ]*")).toList()) {
         lines.addAll(this.font.split(Component.literal(sentence), 306));
      }

      return List.copyOf(lines);
   }

   @Override
   public void onTop(Runnable draw) {
      this.topLayer.add(draw);
   }

   @Override
   public void announce(Component message) {
      this.notification = message;
      this.notificationTicks = 100;
   }

   @Override
   public Path settingsFile() {
      PackSession loaded = this.session;
      return loaded == null ? SettingsFile.of(this.gameDirectory(), "") : loaded.settingsFile();
   }

   @Override
   public void resetSettings() {
      PackSession loaded = this.session;
      if (loaded != null) {
         Minecraft client = this.minecraft;
         client.gui
            .setScreen(
               new ConfirmScreen(
                  yes -> {
                     client.gui.setScreen(this);
                     if (yes) {
                        this.emptySettings();
                     }
                  },
                  Component.translatable("options.velorium.reset_confirm", new Object[]{loaded.packFileName()}),
                  Component.translatable("options.velorium.reset_confirm_detail", new Object[]{loaded.settingsFile().getFileName().toString()})
               )
            );
      }
   }

   private void emptySettings() {
      PackSession loaded = this.session;
      if (loaded != null) {
         MenuValues current = this.values;
         if (current != null) {
            current.clearPending();
         }

         try {
            SettingsFile.write(loaded.settingsFile(), SettingsFile.Stored.empty());
            this.error = null;
         } catch (RuntimeException | IOException var4) {
            this.error = String.valueOf(var4.getMessage());
            Velorium.logger().error("Velorium could not empty {}", loaded.settingsFile(), var4);
            return;
         }

         Velorium.logger().info("{} is back to the settings it declares itself, {} is emptied", loaded.packFileName(), loaded.settingsFile().getFileName());
         this.reloadPack();
      }
   }

   @Override
   public void importSettings(Path file) {
      MenuValues current = this.values;
      if (current != null) {
         Map<String, String> read = new LinkedHashMap<>();

         try (InputStream in = Files.newInputStream(file)) {
            Properties properties = new Properties();
            properties.load(in);
            properties.forEach((name, value) -> read.put(name.toString(), value.toString()));
         } catch (RuntimeException | IOException var9) {
            Velorium.logger().error("Velorium could not import {}", file, var9);
            this.announce(
               Component.translatable("options.velorium.failed_import", new Object[]{name(file)})
                  .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.RED})
            );
            return;
         }

         current.queueAll(read);
         this.announce(
            Component.translatable("options.velorium.imported_settings", new Object[]{name(file)})
               .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.YELLOW})
         );
         this.refresh();
      }
   }

   public void onFilesDrop(List<Path> files) {
      if (this.optionsOpen) {
         if (files.size() != 1) {
            this.announce(Component.translatable("options.velorium.too_many_files").withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.RED}));
         } else {
            this.importSettings(files.getFirst());
         }
      } else {
         this.addPacks(files);
      }
   }

   private void addPacks(List<Path> files) {
      PackList list = this.packList;
      if (list != null) {
         List<Path> packs = files.stream().filter(PackLoader::looksLikeAPack).toList();
         Path directory = PackLoader.directory(this.gameDirectory());

         for (Path pack : packs) {
            String name = name(pack);

            try {
               copyInto(directory, pack);
            } catch (FileAlreadyExistsException var9) {
               this.announce(
                  Component.translatable("options.velorium.copy_error_exists", new Object[]{name})
                     .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.RED})
               );
               list.refresh(list.chosenName());
               return;
            } catch (RuntimeException | IOException var10) {
               Velorium.logger().warn("Velorium could not copy the pack dropped from {}", pack, var10);
               this.announce(
                  Component.translatable("options.velorium.copy_error", new Object[]{name})
                     .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.RED})
               );
               list.refresh(list.chosenName());
               return;
            }
         }

         list.refresh(list.chosenName());
         if (packs.isEmpty()) {
            this.announce(
               (files.size() == 1
                     ? Component.translatable("options.velorium.failed_add_single", new Object[]{name(files.getFirst())})
                     : Component.translatable("options.velorium.failed_add"))
                  .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.RED})
            );
         } else if (packs.size() == 1) {
            String name = name(packs.getFirst());
            this.announce(
               Component.translatable("options.velorium.added_pack", new Object[]{name})
                  .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.YELLOW})
            );
            list.select(name);
            this.refreshViewSwitch();
         } else {
            this.announce(
               Component.translatable("options.velorium.added_packs", new Object[]{packs.size()})
                  .withStyle(new ChatFormatting[]{ChatFormatting.ITALIC, ChatFormatting.YELLOW})
            );
         }
      }
   }

   private static void copyInto(Path directory, Path pack) throws IOException {
      Files.createDirectories(directory);
      Path target = directory.resolve(name(pack));
      if (Files.exists(target)) {
         throw new FileAlreadyExistsException(target.toString());
      } else if (!Files.isDirectory(pack)) {
         Files.copy(pack, target, StandardCopyOption.COPY_ATTRIBUTES);
      } else {
         try (Stream<Path> tree = Files.walk(pack)) {
            for (Path entry : tree.toList()) {
               Path to = target.resolve(pack.relativize(entry).toString());
               if (Files.isDirectory(entry)) {
                  Files.createDirectories(to);
               } else {
                  Files.createDirectories(to.getParent());
                  Files.copy(entry, to, StandardCopyOption.COPY_ATTRIBUTES);
               }
            }
         }
      }
   }

   private static String name(Path path) {
      Path name = path.getFileName();
      return name == null ? path.toString() : name.toString();
   }

   private void applyChanges() {
      PackList list = this.packList;
      if (list != null) {
         PackFile asked = PackChoice.askedFor();
         String chosen = list.chosenName().isEmpty() ? asked.name() : list.chosenName();
         boolean enabled = list.shadersEnabled();
         boolean samePack = chosen.equals(asked.name());
         boolean settingsAreForTheChosenPack = samePack || this.previewing;
         if (!settingsAreForTheChosenPack) {
            MenuValues current = this.values;
            if (current != null) {
               current.clearPending();
            }
         }

         boolean wrote = settingsAreForTheChosenPack && this.writePendingSettings();
         if (!samePack || enabled != asked.enabled()) {
            wrote |= this.writePackFile(chosen, enabled);
         }

         if (wrote) {
            this.reloadPack();
         }

         list.markSelectedApplied();
         this.refreshViewSwitch();
      }
   }

   private boolean writePendingSettings() {
      PackSession loaded = this.session;
      MenuValues current = this.values;
      if (loaded != null && current != null && current.pendingCount() != 0) {
         try {
            SettingsFile.Stored onDisk = SettingsFile.read(loaded.settingsFile());
            current.rebase(onDisk.values(), loaded.forcedText());
            SettingsFile.write(loaded.settingsFile(), new SettingsFile.Stored(current.toSave()));
            current.clearPending();
            this.error = null;
            return true;
         } catch (RuntimeException | IOException var4) {
            this.error = String.valueOf(var4.getMessage());
            Velorium.logger().error("Velorium could not write {}", loaded.settingsFile(), var4);
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean writePackFile(String chosen, boolean enabled) {
      Path file = PackChoice.packFile(this.gameDirectory());

      try {
         PackFile.write(file, PackFile.read(file).withChoice(chosen, enabled));
         this.error = null;
         return true;
      } catch (RuntimeException | IOException var5) {
         this.error = String.valueOf(var5.getMessage());
         Velorium.logger().error("Velorium could not write {}", file, var5);
         return false;
      }
   }

   private void reloadPack() {
      PackChoice.reload(this.gameDirectory());
   }

   private void dropChangesAndClose() {
      this.dropChanges = true;
      this.onClose();
   }

   public void onClose() {
      if (this.dropChanges) {
         MenuValues current = this.values;
         if (current != null) {
            current.clearPending();
         }
      } else {
         this.applyChanges();
      }

      this.closePackList();
      this.minecraft.gui.setScreen(this.parent);
   }

   private void closePackList() {
      PackList list = this.packList;
      if (list != null) {
         try {
            list.close();
         } catch (IOException var3) {
            Velorium.logger().warn("Velorium could not let go of the pack folder watcher", var3);
         }

         this.packList = null;
      }
   }

   private void openFolder() {
      Path directory = PackLoader.directory(this.gameDirectory());

      try {
         Files.createDirectories(directory);
      } catch (IOException var3) {
         Velorium.logger().warn("Velorium could not create {}", directory, var3);
      }

      Desktop.openPath(directory);
   }

   private void syncWithLoadedPack() {
      PackSession loaded = PackChoice.session().orElse(null);
      PackSession held = this.session;
      if (loaded != held) {
         if (!this.previewing || loaded != null && held != null && loaded.packFileName().equals(held.packFileName())) {
            this.previewing = false;
            MenuValues current = this.values;
            if (loaded != null && held != null && current != null && loaded.packFileName().equals(held.packFileName())) {
               this.session = loaded;
               this.values = current.reread(loaded.menu(), loaded.saved().values(), loaded.forcedText());
               this.dropMissingPage();
            } else {
               this.adopt(loaded);
            }

            this.rebuildWidgets();
         }
      }
   }

   private void adopt(@Nullable PackSession loaded) {
      this.session = loaded;
      this.values = loaded == null ? null : MenuValues.of(loaded.menu(), loaded.saved().values(), loaded.forcedText());
      if (loaded == null) {
         this.optionsOpen = false;
      }

      this.dropMissingPage();
   }

   private void dropMissingPage() {
      PackSession loaded = this.session;
      if (loaded == null || !this.page.isEmpty() && loaded.menu().page(this.page).isEmpty()) {
         this.page = "";
         this.history.clear();
      }
   }

   private Path gameDirectory() {
      PackSession loaded = this.session;
      return loaded == null ? Velorium.platform().gameDirectory() : loaded.gameDirectory();
   }
}
