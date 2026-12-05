package dev.velorium.settings;

/**
 * The one-click quality bundles the settings page offers, aimed at weaker
 * hardware. Each preset is nothing but a named combination of the settings
 * that already exist — an upscaling mode, a shadow map scale, a shadow
 * distance and a shadow reuse count — so a preset never does anything the
 * sliders could not, and moving any bundled slider afterwards simply makes
 * the combination Custom (see {@code render.QualityPresets}, which derives
 * the current preset from the live values rather than remembering a click).
 *
 * POTATO is the low-end tier: the world at a third size rebuilt by FSR 1,
 * the smallest shadow map, and — alone among the presets — the temporal
 * fold off, because its two display-resolution history surfaces are memory
 * a machine in this tier may not have.
 */
public enum QualityPreset {
   POTATO("potato", UpscaleMode.ULTRA_PERFORMANCE, 25, 8, 2),
   LOW("low", UpscaleMode.PERFORMANCE, 50, 12, 2),
   BALANCED("balanced", UpscaleMode.BALANCED, 75, 16, 1),
   QUALITY("quality", UpscaleMode.OFF, 100, 32, 0),
   CUSTOM("custom", null, -1, -1, -1);

   private final String word;
   private final UpscaleMode upscaleMode;
   private final int shadowMapScale;
   private final int shadowDistance;
   private final int shadowAmortisation;

   private QualityPreset(String word, UpscaleMode upscaleMode, int shadowMapScale, int shadowDistance, int shadowAmortisation) {
      this.word = word;
      this.upscaleMode = upscaleMode;
      this.shadowMapScale = shadowMapScale;
      this.shadowDistance = shadowDistance;
      this.shadowAmortisation = shadowAmortisation;
   }

   public String word() {
      return this.word;
   }

   public UpscaleMode upscaleMode() {
      return this.upscaleMode;
   }

   public int shadowMapScale() {
      return this.shadowMapScale;
   }

   public int shadowDistance() {
      return this.shadowDistance;
   }

   public int shadowAmortisation() {
      return this.shadowAmortisation;
   }

   public static QualityPreset named(String word) {
      if (word != null) {
         for (QualityPreset preset : values()) {
            if (preset.word.equals(word)) {
               return preset;
            }
         }
      }

      return null;
   }
}
