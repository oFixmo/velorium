package dev.velorium.settings;

/**
 * The upscaling modes the settings page offers. Each preset carries the render
 * scale it draws the world at, as a share of the window in each axis; CUSTOM
 * defers to the player's own percentage, and OFF draws at full size.
 *
 * The percentages are the ones AMD popularised for its FSR presets, and the
 * names keep the words players already know — but the reconstruction is NOT
 * AMD FSR 2, and the settings page says so: the world is upscaled with AMD's
 * FSR 1 shaders (EASU + RCAS) and then steadied by the engine's own temporal
 * fold (motion vectors, depth-tested history, neighbourhood clamp). There is
 * no sub-pixel jitter, so a true temporal upscaler is out of reach — see
 * FLAWLOG §5 and PERF-PLAN §3 for what that would take.
 */
public enum UpscaleMode {
   OFF("off", 100),
   QUALITY("quality", 67),
   BALANCED("balanced", 59),
   PERFORMANCE("performance", 50),
   ULTRA_PERFORMANCE("ultra_performance", 33),
   CUSTOM("custom", 0);

   public static final UpscaleMode DEFAULT = OFF;
   private final String word;
   private final int percent;

   private UpscaleMode(String word, int percent) {
      this.word = word;
      this.percent = percent;
   }

   public String word() {
      return this.word;
   }

   /** The render scale this mode asks for; CUSTOM reads the player's own percentage. */
   public int percent(int customPercent) {
      return this == CUSTOM ? customPercent : this.percent;
   }

   public static UpscaleMode named(String word) {
      if (word != null) {
         for (UpscaleMode mode : values()) {
            if (mode.word.equals(word)) {
               return mode;
            }
         }
      }

      return null;
   }
}
