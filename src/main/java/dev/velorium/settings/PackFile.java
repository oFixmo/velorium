package dev.velorium.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

public record PackFile(String name, boolean enabled, int shadowDistance, int renderScale, int shadowMapScale) {
   public static final String NONE = "none";
   private static final String NAME_KEY = "pack";
   private static final String ENABLED_KEY = "enabled";
   private static final String SHADOW_DISTANCE_KEY = "shadowdistance";
   private static final String RENDER_SCALE_KEY = "renderscale";
   private static final String SHADOW_MAP_SCALE_KEY = "shadowmapscale";
   public static final int MIN_SHADOW_DISTANCE = 0;
   public static final int MAX_SHADOW_DISTANCE = 32;
   public static final int DEFAULT_SHADOW_DISTANCE = 32;
   public static final int MIN_RENDER_SCALE = 25;
   public static final int MAX_RENDER_SCALE = 100;
   public static final int DEFAULT_RENDER_SCALE = 100;
   public static final int MIN_SHADOW_MAP_SCALE = 25;
   public static final int MAX_SHADOW_MAP_SCALE = 100;
   public static final int DEFAULT_SHADOW_MAP_SCALE = 100;
   public static final PackFile EMPTY = new PackFile("", true, 32, 100, 100);

   public PackFile(String name, boolean enabled, int shadowDistance, int renderScale, int shadowMapScale) {
      name = name.trim();
      shadowDistance = Math.clamp((long)shadowDistance, 0, 32);
      renderScale = Math.clamp((long)renderScale, 25, 100);
      shadowMapScale = Math.clamp((long)shadowMapScale, 25, 100);
      this.name = name;
      this.enabled = enabled;
      this.shadowDistance = shadowDistance;
      this.renderScale = renderScale;
      this.shadowMapScale = shadowMapScale;
   }

   public static PackFile read(Path file) throws IOException {
      if (!Files.isRegularFile(file)) {
         return EMPTY;
      } else {
         String content = text(file);
         if (!content.contains("=")) {
            String bare = content.trim();
            return "none".equalsIgnoreCase(bare) ? new PackFile("", false, 32, 100, 100) : new PackFile(bare, true, 32, 100, 100);
         } else {
            String name = "";
            boolean enabled = true;
            int shadowDistance = 32;
            int renderScale = 100;
            int shadowMapScale = 100;

            for (String line : content.lines().toList()) {
               String trimmed = line.trim();
               if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                  int split = trimmed.indexOf(61);
                  if (split >= 0) {
                     String key = trimmed.substring(0, split).trim().toLowerCase(Locale.ROOT);
                     String value = trimmed.substring(split + 1).trim();
                     switch (key) {
                        case "pack":
                           name = value;
                           break;
                        case "enabled":
                           enabled = Boolean.parseBoolean(value);
                           break;
                        case "shadowdistance":
                           shadowDistance = number(value, shadowDistance);
                           break;
                        case "renderscale":
                           renderScale = number(value, renderScale);
                           break;
                        case "shadowmapscale":
                           shadowMapScale = number(value, shadowMapScale);
                     }
                  }
               }
            }

            return new PackFile(name, enabled, shadowDistance, renderScale, shadowMapScale);
         }
      }
   }

   private static String text(Path file) throws IOException {
      String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
      return text.startsWith("\ufeff") ? text.substring(1) : text;
   }

   private static int number(String value, int fallback) {
      try {
         return Integer.parseInt(value);
      } catch (NumberFormatException var3) {
         return fallback;
      }
   }

   public static void write(Path file, PackFile chosen) throws IOException {
      Files.createDirectories(file.getParent());
      Path temporary = file.resolveSibling(file.getFileName() + ".part");
      Files.writeString(
         temporary,
         "pack="
            + chosen.name()
            + "\nenabled="
            + chosen.enabled()
            + "\nshadowdistance="
            + chosen.shadowDistance()
            + "\nrenderscale="
            + chosen.renderScale()
            + "\nshadowmapscale="
            + chosen.shadowMapScale()
            + "\n",
         StandardCharsets.UTF_8
      );

      try {
         try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var6) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException var7) {
         try {
            Files.deleteIfExists(temporary);
         } catch (IOException var5) {
            var7.addSuppressed(var5);
         }

         throw var7;
      }
   }

   public boolean wantsPack() {
      return this.enabled && !this.name.isEmpty();
   }

   public boolean namesNone() {
      return "none".equalsIgnoreCase(this.name);
   }

   public PackFile withName(String name) {
      return new PackFile(name, this.enabled, this.shadowDistance, this.renderScale, this.shadowMapScale);
   }

   public PackFile withEnabled(boolean enabled) {
      return new PackFile(this.name, enabled, this.shadowDistance, this.renderScale, this.shadowMapScale);
   }

   public PackFile withChoice(String name, boolean enabled) {
      return new PackFile(name, enabled, this.shadowDistance, this.renderScale, this.shadowMapScale);
   }

   public PackFile withShadowDistance(int chunks) {
      return new PackFile(this.name, this.enabled, chunks, this.renderScale, this.shadowMapScale);
   }

   public PackFile withRenderScale(int percent) {
      return new PackFile(this.name, this.enabled, this.shadowDistance, percent, this.shadowMapScale);
   }

   public PackFile withShadowMapScale(int percent) {
      return new PackFile(this.name, this.enabled, this.shadowDistance, this.renderScale, percent);
   }
}
