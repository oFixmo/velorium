package dev.velorium.render;

import dev.velorium.Velorium;
import dev.velorium.settings.QualityPreset;
import dev.velorium.settings.UpscaleMode;
import java.nio.file.Path;

/**
 * Applies and recognises the quality presets. Recognition is derived, never
 * stored: the current preset is whichever bundle the live settings exactly
 * match, and Custom when they match none. That keeps the settings page
 * honest for free — a player who picks Low and then moves the shadow slider
 * sees Custom, not a Low that no longer exists — and it makes the options
 * machinery's read-and-push-back round trip a no-op, because applying the
 * derived preset to a state that already equals it changes nothing.
 */
public final class QualityPresets {
   private QualityPresets() {
   }

   public static QualityPreset current() {
      try {
         UpscaleMode mode = UpscaleSettings.mode();
         int shadowMapScale = PackChoice.shadowMapScale();
         int shadowDistance = PackChoice.shadowDistance();
         int amortisation = ShadowAmortisation.frames();

         for (QualityPreset preset : QualityPreset.values()) {
            if (preset != QualityPreset.CUSTOM
               && preset.upscaleMode() == mode
               && preset.shadowMapScale() == shadowMapScale
               && preset.shadowDistance() == shadowDistance
               && preset.shadowAmortisation() == amortisation) {
               return preset;
            }
         }

         return QualityPreset.CUSTOM;
      } catch (RuntimeException notYet) {
         // Asked before the platform or the pack file exists: no bundle can
         // be recognised yet, and Custom is the answer that changes nothing.
         return QualityPreset.CUSTOM;
      }
   }

   public static void apply(QualityPreset asked) {
      if (asked != null && asked != QualityPreset.CUSTOM) {
         Path directory = Velorium.platform().gameDirectory();
         if (UpscaleSettings.mode() != asked.upscaleMode()) {
            UpscaleSettings.setMode(asked.upscaleMode());
         }

         if (PackChoice.shadowDistance() != asked.shadowDistance()) {
            PackChoice.shadowDistance(directory, asked.shadowDistance());
         }

         if (ShadowAmortisation.frames() != asked.shadowAmortisation()) {
            ShadowAmortisation.setFrames(asked.shadowAmortisation());
         }

         // Last: the shadow map scale reloads the pack, and the reload reads
         // every other value back, so it must only happen once they are final.
         if (PackChoice.shadowMapScale() != asked.shadowMapScale()) {
            PackChoice.shadowMapScale(directory, asked.shadowMapScale());
         }

         // Settle what follows from the whole bundle (the fold above all)
         // now that every value the derivation reads is the preset's own.
         UpscaleSettings.applyForPack(PackChoice.renderScale());
         Velorium.logger()
            .info(
               "Quality preset {}: upscaling {}, shadow map {}%, shadow distance {}, shadow reuse {}",
               new Object[]{
                  asked.word(), asked.upscaleMode().word(), asked.shadowMapScale(), asked.shadowDistance(), asked.shadowAmortisation()
               }
            );
      }
   }
}
