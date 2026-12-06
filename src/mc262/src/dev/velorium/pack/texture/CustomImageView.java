package dev.velorium.pack.texture;

import dev.velorium.pack.model.TargetFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public record CustomImageView(String original, TargetFormat format) {
   private static final String PREFIX = "ofCustomImageView_";
   private static final List<TargetFormat> FORMATS = Arrays.stream(TargetFormat.values())
      .sorted(Comparator.<TargetFormat>comparingInt(format -> CustomImages.glslLayout(format).length()).reversed())
      .toList();

   public String name() {
      return "ofCustomImageView_" + CustomImages.glslLayout(this.format) + "_" + this.original;
   }

   public static Optional<CustomImageView> parse(String name) {
      if (!name.startsWith("ofCustomImageView_")) {
         return Optional.empty();
      } else {
         for (TargetFormat format : FORMATS) {
            String head = "ofCustomImageView_" + CustomImages.glslLayout(format) + "_";
            if (name.startsWith(head) && name.length() > head.length()) {
               return Optional.of(new CustomImageView(name.substring(head.length()), format));
            }
         }

         return Optional.empty();
      }
   }

   public static boolean compatible(TargetFormat base, TargetFormat view) {
      return base.bytesPerPixel() == view.bytesPerPixel();
   }

   public static Optional<TargetFormat> requested(TargetFormat base, String type, String layout) {
      if (layout != null && !layout.isEmpty()) {
         return Arrays.stream(TargetFormat.values()).filter(format -> CustomImages.glslLayout(format).equals(layout)).findFirst();
      } else {
         String suffix = !type.startsWith("uimage") && !type.startsWith("usampler")
            ? (!type.startsWith("iimage") && !type.startsWith("isampler") ? "" : "_SINT")
            : "_UINT";
         return !suffix.isEmpty() && !base.name().endsWith(suffix)
            ? Arrays.stream(TargetFormat.values())
               .filter(format -> format.name().endsWith(suffix) && format.components() == base.components() && compatible(base, format))
               .findFirst()
            : Optional.empty();
      }
   }
}
