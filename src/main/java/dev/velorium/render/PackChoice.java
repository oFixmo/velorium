package dev.velorium.render;

import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import dev.velorium.HostReport;
import dev.velorium.Velorium;
import dev.velorium.glsl.LoadClock;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.TranslationCache;
import dev.velorium.pack.load.PackLoader;
import dev.velorium.pack.load.PackReport;
import dev.velorium.pack.option.EngineDefines;
import dev.velorium.pack.option.OptionValue;
import dev.velorium.pack.option.SettingSet;
import dev.velorium.pack.source.OpenedPack;
import dev.velorium.pack.source.ShaderPackSource;
import dev.velorium.pack.texture.CustomStorage;
import dev.velorium.render.pbr.PbrAtlases;
import dev.velorium.render.timing.PassTimings;
import dev.velorium.settings.PackFile;
import dev.velorium.settings.PackSession;
import dev.velorium.settings.QualityPreset;
import dev.velorium.settings.SettingsFile;
import dev.velorium.settings.SettingsLayers;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.util.Util;

public final class PackChoice {
   public static final String NO_PACK = "none";
   private static volatile Path reported;
   private static volatile PackSession session;
   private static volatile String lastError;
   private static volatile List<String> removed = List.of();
   private static volatile boolean packsFirst = true;
   private static volatile boolean packOff;
   private static volatile boolean packMissing;
   private static volatile PackFile askedFor = PackFile.EMPTY;
   private static volatile boolean primed;
   private static volatile int shadowDistance = 32;

   private PackChoice() {
   }

   public static void load(Path gameDirectory) {
      PassTimings.resetCensus();
      DriverTrig.read(gameDirectory);
      RawLocals.read(gameDirectory);
      LoadClock.reset();
      TranslationCache.reset();
      CustomStorage.clear();
      TerrainSampler.breaksAnisotropy(false);
      int openings = ShaderPackSource.openings();
      LegacyTerrainFilter.read(gameDirectory);
      session = null;
      lastError = null;
      removed = List.of();
      packsFirst = true;
      packOff = false;
      packMissing = false;
      askedFor = PackFile.EMPTY;
      primed = false;
      PackChain live = null;

      try {
         askedFor = PackFile.read(packFile(gameDirectory));
         primed = true;
         shadowDistance = askedFor.shadowDistance();
         UpscaleSettings.applyForPack(askedFor.renderScale());
         SettingSet.shadowMapScale(askedFor.shadowMapScale());
         // Test hook, in the velorium.* property family with the others:
         // -Dvelorium.qualityPreset=potato applies a preset once per load,
         // so a headless rig can drive what the options screen drives.
         QualityPreset hooked = QualityPreset.named(System.getProperty("velorium.qualityPreset", "").trim().toLowerCase(Locale.ROOT));
         if (hooked != null && hooked != QualityPreset.CUSTOM) {
            QualityPresets.apply(hooked);
         }
         List<Path> packs = PackLoader.candidates(gameDirectory);
         if (packs.isEmpty()) {
            TerrainDraw.wanted(false);
            EntityDraw.wanted(false);
            HandDraw.wanted(false);
            if (namedAPack()) {
               packIsMissing(gameDirectory);
               OpenedPack.forgetKept();
            } else {
               lastError = "No shader pack in " + PackLoader.directory(gameDirectory);
               Velorium.logger().info("No shader pack in {}, nothing to draw", PackLoader.directory(gameDirectory));
               OpenedPack.forgetKept();
            }
         } else {
            Path pack = choose(packs, askedFor).orElse(null);
            if (pack == null) {
               TerrainDraw.wanted(false);
               EntityDraw.wanted(false);
               HandDraw.wanted(false);
               if (namedAPack()) {
                  packIsMissing(gameDirectory);
                  OpenedPack.forgetKept();
               } else {
                  packOff = true;
                  Velorium.logger()
                     .info(
                        "No pack asked for, so none of the {} in {} is read and the game draws its own image. Pick one in the settings screen, or name it in {}",
                        new Object[]{packs.size(), PackLoader.directory(gameDirectory), packFile(gameDirectory)}
                     );
                  OpenedPack.forgetKept();
               }
            } else if (HostReport.otherBackend()) {
               TerrainDraw.wanted(false);
               EntityDraw.wanted(false);
               HandDraw.wanted(false);
               lastError = ShaderPackSource.nameOf(pack)
                  + " is not drawn on the "
                  + HostReport.backend()
                  + " backend: set Graphics API to \"Prefer Vulkan (Experimental)\" under Options, Video Settings, and restart";
               OpenedPack.forgetKept();
            } else {
               SettingsLayers.Resolved settings = open(gameDirectory, pack);
               Map<String, OptionValue> chosen = new LinkedHashMap<>(settings.chosen());
               EngineOptions.Read engine = EngineOptions.take(chosen);
               packsFirst = engine.packsFirst();
               PackChain.chainWanted(engine.chain());
               TerrainDraw.wanted(engine.terrain());
               TerrainDraw.shadowWanted(engine.shadow());
               SkyDraw.wanted(engine.sky());
               EntityDraw.wanted(engine.entities());
               HandDraw.wanted(engine.hand());
               CloudDraw.wanted(engine.clouds());
               WeatherDraw.wanted(engine.weather());
               ParticleDraw.wanted(engine.particles());
               PackDump.configure(engine.dump(), gameDirectory.resolve("velorium").resolve("dump.txt"));
               List<String> required = new ArrayList<>(PackLoader.properties(pack).requiredFeatures());
               Set<String> served = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
               served.addAll(
                  List.of(
                     "BLOCK_EMISSION_ATTRIBUTE",
                     "COMPUTE_SHADERS",
                     "CUSTOM_IMAGES",
                     "ENTITY_TRANSLUCENT",
                     "HIGHER_SHADOWCOLOR",
                     "REVERSED_CULLING",
                     "SSBO",
                     "SEPARATE_HARDWARE_SAMPLERS"
                  )
               );
               if (BufferBlending.served()) {
                  served.add("PER_BUFFER_BLENDING");
               }

               required.removeIf(served::contains);
               if (!required.isEmpty()) {
                  PackChain.stop();
                  String names = String.join(", ", required);
                  String named = ShaderPackSource.nameOf(pack);
                  lastError = named + " requires " + names + ", which this engine does not serve";
                  Velorium.logger().error("{} requires {}, which this engine does not serve, so nothing is drawn", named, names);
                  OpenedPack.forgetKept();
               } else {
                  if (askedFor.shadowMapScale() < 100) {
                     Velorium.logger()
                        .info(
                           "The shadow map scale stands at {}%, so the size in force for this pack's shadow map, its own setting for it included, is rewritten to that fraction wherever it is written as a plain number",
                           askedFor.shadowMapScale()
                        );
                  }

                  PackDefines.install();
                  report(pack);

                  try (OpenedPack opened = OpenedPack.openKept(pack, chosen, settings.profile())) {
                     String place = PackPlace.place(opened.source());
                     String world = PackPlace.world();
                     PackValues values = PackValues.read(opened, place);
                     TerrainSampler.breaksAnisotropy(values.breaksAnisotropy());
                     long began = System.nanoTime();
                     PackProgram.Chain chain = PackProgram.loadChain(opened, place, engine.passes(), engine.families());
                     Velorium.logger()
                        .info(
                           "Read {} programs of {} in {} ms", new Object[]{chain.programs().size(), chain.packName(), (System.nanoTime() - began) / 1000000L}
                        );
                     List<String> refusals = chain.chain().refusals();
                     if (!refusals.isEmpty()) {
                        PackChain.stop();
                        refusals.forEach(refusal -> Velorium.logger().error("{}", refusal));
                        lastError = chain.packName() + " cannot be drawn as it stands: " + refusals.get(0);
                        Velorium.logger().error("{} cannot be drawn as it stands, nothing will be drawn", chain.packName());
                        return;
                     }

                     announceRemoved(chain);
                     live = new PackChain(chain, values, world, engine.seed(), opened, pack, chosen, settings.profile());
                     PackChain.activate(live);
                     live.terrain.read(opened);
                     DriverTrig.announce();
                     Velorium.logger().info("Opened {} {} times to load it", chain.packName(), ShaderPackSource.openings() - openings);
                     Velorium.logger()
                        .info(
                           "Flattening the chain's units cost {} ms over {} of them with {} more handed back by an opening that had already built them, the pack report's own walk not counted; translating cost {} ms over {} translator calls before the chain went live; the modules follow on the draws and the workers, counted into the report that closes the warmup",
                           new Object[]{
                              LoadClock.expansionMillis(),
                              LoadClock.expanded(),
                              LoadClock.expansionsServed(),
                              LoadClock.translationMillis(),
                              LoadClock.translated()
                           }
                        );
                     Velorium.logger()
                        .info(
                           "Translation cache: {} programs served from disk, {} translated, counted at the same point of the load as the line above",
                           TranslationCache.served(),
                           TranslationCache.translated()
                        );
                     String refused = TranslationCache.takeRefusal();
                     if (!refused.isEmpty()) {
                        Velorium.logger()
                           .warn("In the translation cache, {}, so it was translated instead. Said once a run: nothing about it stops a pack loading", refused);
                     }
                  }

                  live.startFamilyPrefetch();
                  turnOffImprovedTransparency();
                  if (!engine.chain()) {
                     EngineOptions.announceChainOff();
                  }

                  if (!engine.entities()) {
                     EngineOptions.announceEntitiesOff(gameDirectory);
                  }

                  if (!engine.hand()) {
                     EngineOptions.announceHandOff(gameDirectory);
                  }

                  if (!engine.clouds()) {
                     EngineOptions.announceCloudsOff(gameDirectory);
                  }

                  if (!engine.weather()) {
                     EngineOptions.announceWeatherOff(gameDirectory);
                  }
               }
            }
         }
      } catch (GpuDeviceLossException var21) {
         throw var21;
      } catch (RuntimeException | IOException var22) {
         PackChain.stop();
         lastError = "Could not prepare this pack: " + var22;
         Velorium.logger().error("Velorium could not prepare a pack's chain", var22);
      }
   }

   private static void report(Path pack) {
      if (!pack.equals(reported)) {
         reported = pack;

         try {
            Util.backgroundExecutor().execute(() -> {
               try {
                  PackReport.log(PackLoader.load(pack));
               } catch (RuntimeException | IOException var2x) {
                  PackReport.couldNotRead(ShaderPackSource.nameOf(pack), var2x);
                  reported = null;
               }
            });
         } catch (RejectedExecutionException var2) {
            reported = null;
         }
      }
   }

   private static boolean namedAPack() {
      PackFile asked = askedFor;
      return asked.wantsPack() && !asked.namesNone();
   }

   private static void packIsMissing(Path gameDirectory) {
      packMissing = true;
      lastError = "No pack named '" + askedFor.name() + "' in " + PackLoader.directory(gameDirectory) + ", so nothing is drawn";
      Velorium.logger()
         .error(
            "{} names '{}', and no pack of that name is in {}, so nothing is drawn. Check the name, or pick a pack in the settings screen",
            new Object[]{packFile(gameDirectory), askedFor.name(), PackLoader.directory(gameDirectory)}
         );
   }

   public static Path packFile(Path gameDirectory) {
      return gameDirectory.resolve("velorium").resolve("pack.txt");
   }

   public static void turnOffImprovedTransparency() {
      if (PackChain.drawingPack()) {
         Options options = Minecraft.getInstance().options;
         if ((Boolean)options.improvedTransparency().get()) {
            options.improvedTransparency().set(false);
            options.graphicsPreset().set(GraphicsPreset.CUSTOM);
         }
      }
   }

   private static Optional<Path> choose(List<Path> packs, PackFile asked) {
      if (!asked.wantsPack()) {
         return Optional.empty();
      } else {
         for (Path pack : packs) {
            if (pack.getFileName().toString().equals(asked.name())) {
               return Optional.of(pack);
            }
         }

         String wanted = asked.name().toLowerCase(Locale.ROOT);

         for (Path packx : packs) {
            if (packx.getFileName().toString().toLowerCase(Locale.ROOT).equals(wanted)) {
               return Optional.of(packx);
            }
         }

         if (asked.namesNone()) {
            return Optional.empty();
         } else {
            for (Path packxx : packs) {
               if (packxx.getFileName().toString().toLowerCase(Locale.ROOT).contains(wanted)) {
                  return Optional.of(packxx);
               }
            }

            return Optional.empty();
         }
      }
   }

   private static SettingsLayers.Resolved open(Path gameDirectory, Path pack) throws IOException {
      Minecraft minecraft = Minecraft.getInstance();
      PackSession opened = PackSession.read(gameDirectory, pack, minecraft == null ? "en_us" : minecraft.options.languageCode);
      session = opened;
      Velorium.logger()
         .info(
            "{} lays out {} settings pages and {} settings, named by {}",
            new Object[]{
               opened.packFileName(),
               opened.menu().pages().size(),
               opened.menu().optionCount(),
               opened.menu().lang().file().isEmpty() ? "nothing, so its own identifiers are shown" : opened.menu().lang().file()
            }
         );
      List<String> unshown = opened.menu().warnings();
      if (!unshown.isEmpty()) {
         Velorium.logger().warn("{} entries of this pack's menu name nothing it has, and are shown blank or greyed: {}", unshown.size(), unshown);
      }

      switch (opened.carried().carry()) {
         case MOVED:
            Velorium.logger()
               .info(
                  "Moved {} of this pack's settings into {}, which is the file Iris reads too. They were in {}, which this engine kept before, and that file is now renamed aside. A profile chosen back then counts here as the values it named, the old file having stored only what differed from it",
                  new Object[]{opened.saved().values().size(), opened.settingsFile(), SettingsFile.legacy(gameDirectory, opened.packFileName())}
               );
            break;
         case UNKNOWN_PROFILE:
            Velorium.logger()
               .warn(
                  "{} holds settings this engine kept before they moved, under the profile {}, which this version of the pack no longer declares. What it stored is only the difference from that profile, so it cannot be completed and nothing has been moved. Pick the settings again and press Apply, or edit {} by hand",
                  new Object[]{opened.carried().file(), opened.carried().profile(), opened.settingsFile()}
               );
            break;
         case FAILED:
            Velorium.logger()
               .warn(
                  "Could not move this pack's settings, and {} is what could not be read or written. Nothing has been changed on disk, the pack is drawn with its own defaults, and the next load tries again",
                  opened.carried().file()
               );
         case NOTHING:
      }

      List<String> stale = opened.stale();
      if (!stale.isEmpty()) {
         Velorium.logger()
            .info(
               "{} settings in {} name nothing {} shows and are kept as they are: {}",
               new Object[]{stale.size(), opened.settingsFile(), opened.packFileName(), stale}
            );
      }

      EngineOptions.announceForced(gameDirectory, opened);
      return opened.settings();
   }

   private static void announceRemoved(PackProgram.Chain chain) {
      Map<String, PackProgram.Refusal> refused = chain.removed();
      if (!refused.isEmpty()) {
         List<String> said = new ArrayList<>();
         refused.forEach(
            (program, refusal) -> said.add((chain.place().isEmpty() ? program : chain.place() + "/" + program) + " is not run: it " + refusal.reason())
         );
         removed = List.copyOf(said);
         said.forEach(line -> Velorium.logger().warn("{}", line));
         Velorium.logger()
            .warn("{} passes of {} are out for that reason and the rest of the chain runs, rebuilt on what is left", refused.size(), chain.packName());
      }
   }

   public static Optional<PackSession> session() {
      return Optional.ofNullable(session);
   }

   public static List<String> removedPasses() {
      return removed;
   }

   public static Optional<String> lastError() {
      String error = lastError;
      if (error == null && PackChain.stopped()) {
         error = "This pack stopped drawing after an error, see the log";
      }

      return Optional.ofNullable(error);
   }

   static void error(String error) {
      lastError = error;
   }

   public static boolean opensOnPacks() {
      return packsFirst;
   }

   public static boolean noPackWanted() {
      return packOff;
   }

   public static boolean packMissing() {
      return packMissing;
   }

   public static PackFile askedFor() {
      prime();
      return askedFor;
   }

   /**
    * Adopts the file's values before the first full load, once.
    *
    * Sodium's option storage reads the bound getters and applies its stored
    * values back through the setters when its own config loads, which happens
    * before the pack pipeline's first load() reads pack.txt. Unprimed, the
    * getter answered PackFile.EMPTY's 100 and the setter then wrote that 100
    * into the file, silently normalising a hand-written renderscale (or
    * shadow scale) away on first boot. Priming makes the getter answer the
    * file's own value from the start, so the round trip is a no-op.
    */
   private static void prime() {
      if (!primed) {
         synchronized (PackChoice.class) {
            if (!primed) {
               try {
                  askedFor = PackFile.read(packFile(Velorium.platform().gameDirectory()));
                  shadowDistance = askedFor.shadowDistance();
                  primed = true;
               } catch (RuntimeException | IOException notYet) {
                  // No platform yet, or no readable file: stay unprimed and
                  // let the next call (or load()) try again.
               }
            }
         }
      }
   }

   /**
    * Whether a setter call is Sodium's config machinery, not a person's
    * choice. When Sodium constructs its config (once per boot, as the game
    * finishes loading) it first reads each option from its binding and
    * then resets every binding to the option's in-memory value, which for
    * these pack.txt-backed options is the option builder's DEFAULT — so
    * the default is pushed back through the setter, and honouring it
    * overwrote a hand-written file value on every boot, which is what used
    * to normalise a written renderscale to 100. A genuine edit cannot look
    * like that: it is made in the options screen, which is the screen open
    * when the setter is called. So a call carrying the default, while the
    * file says otherwise, with no options screen open, is the machinery
    * and is refused; everything else is a real choice and goes through.
    */
   private static boolean machineryPush(int pushed, int optionDefault, int fileValue) {
      if (pushed != optionDefault || fileValue == pushed) {
         return false;
      } else {
         Minecraft minecraft = Minecraft.getInstance();
         Object screen = minecraft == null ? null : minecraft.gui.screen();
         String name = screen == null ? "" : screen.getClass().getName();
         return !name.startsWith("net.caffeinemc.mods.sodium") && !name.startsWith("dev.velorium.screen");
      }
   }

   public static int shadowDistance() {
      prime();
      return shadowDistance;
   }

   public static void shadowDistance(Path gameDirectory, int chunks) {
      int clamped = PackFile.EMPTY.withShadowDistance(chunks).shadowDistance();
      Path file = packFile(gameDirectory);

      try {
         PackFile current = PackFile.read(file);
         if (machineryPush(clamped, 32, current.shadowDistance())) {
            Velorium.logger()
               .info("Ignoring the shadow distance {} pushed by the options machinery, not chosen in the options screen; the {} in {} stands", new Object[]{clamped, current.shadowDistance(), file});
            return;
         }

         shadowDistance = clamped;
         if (current.shadowDistance() != clamped) {
            PackFile.write(file, current.withShadowDistance(chunks));
         }
      } catch (RuntimeException | IOException var4) {
         Velorium.logger().error("Velorium could not write the shadow distance to {}", file, var4);
      }
   }

   public static int renderScale() {
      prime();
      return askedFor.renderScale();
   }

   public static void renderScale(Path gameDirectory, int percent) {
      prime();
      Path file = packFile(gameDirectory);

      try {
         PackFile current = PackFile.read(file);
         if (machineryPush(percent, 100, current.renderScale())) {
            Velorium.logger()
               .info("Ignoring the render scale {} pushed by the options machinery, not chosen in the options screen; the {} in {} stands", new Object[]{percent, current.renderScale(), file});
            return;
         }

         askedFor = askedFor.withRenderScale(percent);
         UpscaleSettings.applyForPack(askedFor.renderScale());
         if (current.renderScale() != percent) {
            PackFile.write(file, current.withRenderScale(percent));
         }
      } catch (RuntimeException | IOException var4) {
         Velorium.logger().error("Velorium could not write the render scale to {}", file, var4);
      }
   }

   public static int shadowMapScale() {
      prime();
      return askedFor.shadowMapScale();
   }

   public static void shadowMapScale(Path gameDirectory, int percent) {
      prime();
      Path file = packFile(gameDirectory);

      try {
         PackFile current = PackFile.read(file);
         if (machineryPush(percent, 100, current.shadowMapScale())) {
            Velorium.logger()
               .info("Ignoring the shadow map scale {} pushed by the options machinery, not chosen in the options screen; the {} in {} stands", new Object[]{percent, current.shadowMapScale(), file});
            return;
         }

         askedFor = askedFor.withShadowMapScale(percent);
         SettingSet.shadowMapScale(askedFor.shadowMapScale());
         if (current.shadowMapScale() != percent) {
            PackFile.write(file, current.withShadowMapScale(percent));
         }
      } catch (RuntimeException | IOException var4) {
         Velorium.logger().error("Velorium could not write the shadow map scale to {}", file, var4);
      }

      reload(gameDirectory);
   }

   static boolean reloadIfTheWorldMoved(Path gameDirectory) {
      boolean stale = PackDefines.stale();
      boolean moved = PackPlace.moved();
      if (!stale && !moved) {
         return false;
      } else {
         if (moved) {
            Velorium.logger()
               .info(
                  "Left {} for {}: a dimension replaces the root rather than layering over it, so the whole pack is read, translated and its colour targets allocated again, which is the hitch at the portal",
                  PackPlace.settled(),
                  PackPlace.world()
               );
         } else if (PackDefines.distantHorizonsMoved()) {
            Velorium.logger()
               .info(
                  "Distant Horizons is drawing a far terrain now, or has stopped, so the pack is read again against DISTANT_HORIZONS: the symbol is what a pack branches its distant land on, and it cannot be right for both"
               );
         } else if (PackDefines.textureFormatMoved()) {
            Velorium.logger()
               .info(
                  "The resource packs {}, so the pack is read again against MC_TEXTURE_FORMAT_LAB_PBR and the revision beside it: those are what a pack branches its material decode on, and they cannot be right for both",
                  textureFormatDeclared()
               );
         } else {
            Velorium.logger().info("The world's own registries are here now, reloading the pack so what names a tag resolves against them");
         }

         readAgain(gameDirectory);
         return true;
      }
   }

   private static String textureFormatDeclared() {
      EngineDefines.TextureFormat format = PbrAtlases.format();
      if (format == null) {
         return "declare no texture format any more";
      } else {
         String version = format.version() == null ? "" : " " + format.version();
         return "declare " + format.name() + version + " now";
      }
   }

   public static void reload(Path gameDirectory) {
      reported = null;
      readAgain(gameDirectory);
   }

   private static void readAgain(Path gameDirectory) {
      PackChain previous = PackChain.takeDown();
      if (previous != null) {
         try {
            previous.release();
         } catch (GpuDeviceLossException var3) {
            throw var3;
         } catch (RuntimeException var4) {
            Velorium.logger()
               .error(
                  "Velorium could not hand back everything the pack being replaced held, so the buffers and images its release had not reached stay allocated until the game is closed",
                  var4
               );
         }
      }

      load(gameDirectory);
      PackDefines.settle();
      PackPlace.settle();
   }
}
