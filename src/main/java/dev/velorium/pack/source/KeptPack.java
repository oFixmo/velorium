package dev.velorium.pack.source;

import dev.velorium.Velorium;
import dev.velorium.pack.option.EngineDefines;
import dev.velorium.pack.option.OptionValue;
import dev.velorium.pack.option.SettingSet;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

final class KeptPack {
   private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("velorium.keepPackOpen", "true"));
   private static final int MOST_ENTRIES = 20000;
   private static volatile KeptPack.Held held;

   private KeptPack() {
   }

   static OpenedPack open(Path packPath, Map<String, OptionValue> chosen, String profile) throws IOException {
      if (!ENABLED) {
         Velorium.logger().info("Pack opened afresh: kept openings are off, property=velorium.keepPackOpen");
         return OpenedPack.open(packPath, chosen, profile);
      } else {
         KeptPack.Key wanted = KeptPack.Key.of(packPath, chosen, profile);
         String print = fingerprint(packPath);
         KeptPack.Held standing = held;
         if (standing != null && print != null && wanted.equals(standing.key()) && print.equals(standing.print()) && atTheAskedScale(standing)) {
            ShaderPackSource source = standing.pack().source();
            Velorium.logger()
               .info(
                  "The pack was already open and is read again from that opening: {} files and {} flattened units kept, property=velorium.keepPackOpen",
                  source.filesRead(),
                  source.unitsFlattened()
               );
            return standing.pack();
         } else {
            OpenedPack opened = OpenedPack.open(packPath, chosen, profile);
            Velorium.logger().info("Pack opened afresh: {}, property=velorium.keepPackOpen", why(standing, print, wanted));
            held = print == null ? null : new KeptPack.Held(opened, wanted, print);
            drop(standing);
            return opened;
         }
      }
   }

   static void forget() {
      KeptPack.Held standing = held;
      held = null;
      drop(standing);
   }

   static boolean holds(OpenedPack pack) {
      KeptPack.Held standing = held;
      return standing == null ? false : standing.pack() == pack;
   }

   private static boolean atTheAskedScale(KeptPack.Held standing) {
      return standing.pack().settings().scale() == SettingSet.askedShadowMapScale();
   }

   private static String why(KeptPack.Held standing, String print, KeptPack.Key wanted) {
      if (standing == null) {
         return "none was held";
      } else if (print == null) {
         return "this one is not fingerprinted, so it will not be held either";
      } else if (!wanted.equals(standing.key())) {
         return "the pack, its settings or the machine's defines have moved";
      } else {
         return !atTheAskedScale(standing) ? "the shadow map scale has moved" : "its files have moved on the disk";
      }
   }

   private static void drop(KeptPack.Held standing) {
      if (standing != null) {
         try {
            standing.pack().source().close();
         } catch (RuntimeException | IOException var2) {
            Velorium.logger().warn("Velorium could not close the pack opening it was holding", var2);
         }
      }
   }

   private static String fingerprint(Path packPath) {
      List<String> entries = new ArrayList<>();

      try (Stream<Path> walk = Files.walk(packPath)) {
         for (Path path : (Iterable<Path>) walk::iterator) {
            if (entries.size() >= 20000) {
               return null;
            }

            BasicFileAttributes attributes;
            try {
               attributes = Files.readAttributes(path, BasicFileAttributes.class);
            } catch (IOException var8) {
               entries.add(packPath.relativize(path) + " unreadable");
               continue;
            }

            if (attributes.isDirectory()) {
               entries.add(packPath.relativize(path) + " dir");
            } else {
               entries.add(packPath.relativize(path) + " " + attributes.size() + " " + attributes.lastModifiedTime().toMillis());
            }
         }
      } catch (RuntimeException | IOException var10) {
         return null;
      }

      Collections.sort(entries);
      MessageDigest digest = sha256();

      for (String entry : entries) {
         digest.update(entry.getBytes(StandardCharsets.UTF_8));
         digest.update((byte)0);
      }

      return HexFormat.of().formatHex(digest.digest());
   }

   private static MessageDigest sha256() {
      try {
         return MessageDigest.getInstance("SHA-256");
      } catch (NoSuchAlgorithmException var1) {
         throw new IllegalStateException("SHA-256 is required of every Java runtime", var1);
      }
   }

   private record Held(OpenedPack pack, KeptPack.Key key, String print) {
   }

   private record Key(Path packPath, String settings, String profile, Map<String, String> defines) {
      static KeptPack.Key of(Path packPath, Map<String, OptionValue> chosen, String profile) {
         List<String> written = new ArrayList<>(chosen.size());
         chosen.forEach((name, value) -> written.add(name + " " + value.isBoolean() + " " + Objects.toString(value.asText(), "")));
         Collections.sort(written);
         return new KeptPack.Key(packPath, String.join("\n", written), profile, Map.copyOf(EngineDefines.table(EngineDefines.machine())));
      }
   }
}
