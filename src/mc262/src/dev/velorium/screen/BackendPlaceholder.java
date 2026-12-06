package dev.velorium.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public final class BackendPlaceholder extends Screen {
   @Nullable
   private final Screen parent;
   @Nullable
   private MultiLineLabel message;

   public BackendPlaceholder(@Nullable Screen parent) {
      super(Component.literal("Velorium"));
      this.parent = parent;
   }

   protected void init() {
      super.init();
      MultiLineLabel label = MultiLineLabel.create(this.font, Component.translatable("options.velorium.backend_placeholder"), this.width - 50);
      this.message = label;
      int textSize = (label.getLineCount() + 1) * 9;
      this.addRenderableWidget(
         Button.builder(Component.translatable("options.velorium.backend_switch"), var1x -> this.switchToVulkan())
            .bounds(this.width / 2 - 155, 100 + textSize, 150, 20)
            .build()
      );
      this.addRenderableWidget(
         Button.builder(Component.translatable("options.velorium.backend_return"), var1x -> this.onClose())
            .bounds(this.width / 2 - 155 + 160, 100 + textSize, 150, 20)
            .build()
      );
   }

   private void switchToVulkan() {
      Minecraft minecraft = Minecraft.getInstance();
      minecraft.options.preferredGraphicsBackend().set(PreferredGraphicsApi.VULKAN);
      minecraft.options.save();
      IntegratedServer server = minecraft.getSingleplayerServer();
      if (minecraft.isLocalServer() && server != null) {
         server.halt(true);
      }

      minecraft.disconnectWithSavingScreen();
      minecraft.stop();
   }

   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
      super.extractRenderState(graphics, mouseX, mouseY, a);
      graphics.centeredText(this.font, this.title, this.width / 2, 50, -1);
      MultiLineLabel label = this.message;
      if (label != null) {
         label.visitLines(TextAlignment.CENTER, this.width / 2, 70, 9, graphics.textRenderer());
      }
   }

   public void onClose() {
      Minecraft.getInstance().gui.setScreen(this.parent);
   }
}
