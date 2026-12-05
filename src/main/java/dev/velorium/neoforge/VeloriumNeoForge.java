package dev.velorium.neoforge;

import dev.velorium.Velorium;
import dev.velorium.platform.EngineStages;
import dev.velorium.render.pbr.PbrAtlases;
import dev.velorium.screen.PackScreens;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.FlipFrameEvent;
import net.neoforged.neoforge.client.event.FrameGraphSetupEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.ClientTickEvent.Pre;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterLevel;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterOpaqueBlocks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterOpaqueFeatures;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterTranslucentFeatures;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppingEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(
   value = "velorium",
   dist = {Dist.CLIENT}
)
public final class VeloriumNeoForge {
   public VeloriumNeoForge(IEventBus modBus, ModContainer container) {
      Velorium.initClient(new NeoForgePlatform());
      container.registerExtensionPoint(IConfigScreenFactory.class, (IConfigScreenFactory)(var0, modListScreen) -> PackScreens.open(modListScreen));
      VeloriumKeys.register(modBus);
      NeoForge.EVENT_BUS.addListener(FlipFrameEvent.class, var0 -> EarlyWindow.close());
      modBus.addListener(FMLClientSetupEvent.class, var0 -> EngineStages.clientSetup());
      NeoForge.EVENT_BUS.addListener(Pre.class, var0 -> EngineStages.clientTickStart());
      NeoForge.EVENT_BUS.addListener(Post.class, var0 -> EngineStages.clientTick());
      modBus.addListener(TextureAtlasStitchedEvent.class, this::onAtlasStitched);
      NeoForge.EVENT_BUS.addListener(FrameGraphSetupEvent.class, event -> EngineStages.frameGraphSetup(event.getModelViewMatrix(), event.getCameraState().pos));
      NeoForge.EVENT_BUS.addListener(AfterOpaqueBlocks.class, var0 -> EngineStages.afterOpaqueBlocks());
      NeoForge.EVENT_BUS.addListener(AfterOpaqueFeatures.class, var0 -> EngineStages.afterOpaqueFeatures());
      NeoForge.EVENT_BUS.addListener(AfterTranslucentFeatures.class, var0 -> EngineStages.afterTranslucentFeatures());
      NeoForge.EVENT_BUS.addListener(AfterLevel.class, var0 -> EngineStages.afterLevel());
      NeoForge.EVENT_BUS.addListener(LoggingOut.class, var0 -> EngineStages.leaveWorld());
      NeoForge.EVENT_BUS.addListener(ClientStoppingEvent.class, var0 -> EngineStages.closeClient());
   }

   private void onAtlasStitched(TextureAtlasStitchedEvent event) {
      TextureAtlas atlas = event.getAtlas();
      PbrAtlases.stitched(atlas.location(), atlas.getTexture(), atlas.getTextures().values());
   }
}
