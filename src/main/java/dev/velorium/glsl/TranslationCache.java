package dev.velorium.glsl;

import dev.velorium.pack.model.AlphaTest;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.option.EngineDefines;
import dev.velorium.pack.source.IncludeExpander;
import dev.velorium.pack.texture.VolumeAtlas;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterOutputStream;

public final class TranslationCache {
   private static final String DIRECTORY_PROPERTY = "velorium.translationDir";
   private static final String FOLDER = "translations";
   private static final String SUFFIX = ".tr";
   private static final String PART_SUFFIX = ".part";
   private static final String EDITION_SEPARATOR = "_";
   private static final int DIGEST_BYTES = 32;
   private static final long MOST_BYTES = 67108864L;
   private static final long CEILING_BYTES = 268435456L;
   private static final long SWEEP_TARGET = 201326592L;
   private static final long SWEEP_BACKOFF_NANOS = 60000000000L;
   private static final AtomicLong SERVED = new AtomicLong();
   private static final AtomicLong TRANSLATED = new AtomicLong();
   private static final AtomicLong BYTES = new AtomicLong();
   private static final AtomicReference<String> REFUSAL = new AtomicReference<>("");
   private static final Object LOCK = new Object();
   private static volatile Path directory;
   private static volatile String problem = "";
   private static volatile long nextSweepNanos;
   private static volatile boolean refused;

   private TranslationCache() {
   }

   public static void install(Path parent, String edition, String family) {
      open(parent.resolve("translations").resolve(plain(edition)), plain(family));
   }

   private static void open(Path mine, String family) {
      synchronized (LOCK) {
         try {
            Files.createDirectories(mine);
            if (!family.isEmpty()) {
               touch(mine);
               dropOtherEditions(mine.getParent(), mine, family);
            }

            BYTES.set(total(scan(mine, true)));
            directory = mine;
            problem = "";
         } catch (RuntimeException | IOException var5) {
            directory = null;
            problem = var5.toString();
         }
      }
   }

   public static String problem() {
      return problem;
   }

   public static boolean installed() {
      return directory != null;
   }

   public static String takeRefusal() {
      return REFUSAL.getAndSet("");
   }

   private static void refuse(String what) {
      if (!refused) {
         refused = true;
         REFUSAL.set(what);
      }
   }

   public static long served() {
      return SERVED.get();
   }

   public static long translated() {
      return TRANSLATED.get();
   }

   public static void reset() {
      SERVED.set(0L);
      TRANSLATED.set(0L);
   }

   static ProgramTranslator.TranslatedProgram lookup(String key, VertexInputs inputs) {
      Path root = directory;
      if (key != null && root != null) {
         Path file = root.resolve(key + ".tr");

         byte[] raw;
         try {
            if (Files.size(file) > 67108864L) {
               refuse("a stored translation is larger than any translation is");
               return null;
            }

            raw = Files.readAllBytes(file);
         } catch (IOException var10) {
            return null;
         } catch (OutOfMemoryError var11) {
            refuse("there was no room to read a stored translation");
            return null;
         }

         int length = raw.length - 32;
         if (length > 0 && answersForItself(raw, length)) {
            ProgramTranslator.TranslatedProgram program;
            try {
               byte[] blob = inflate(raw, length);
               program = TranslatedProgramCodec.read(blob, blob.length, inputs);
            } catch (RuntimeException | IOException var8) {
               return null;
            } catch (OutOfMemoryError var9) {
               refuse("a stored translation did not fit the heap once it was unpacked");
               return null;
            }

            touch(file);
            SERVED.incrementAndGet();
            return program;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   static void store(String key, ProgramTranslator.TranslatedProgram program) {
      TRANSLATED.incrementAndGet();
      Path root = directory;
      if (key != null && root != null) {
         byte[] raw;
         try {
            raw = deflate(TranslatedProgramCodec.write(program));
         } catch (RuntimeException | IOException var10) {
            return;
         }

         Path file = root.resolve(key + ".tr");
         Path part = root.resolve(key + "-" + Long.toHexString(Thread.currentThread().threadId()) + ".part");

         try {
            Files.write(part, raw);
            Files.write(part, sha256(raw), StandardOpenOption.APPEND);
            move(part, file);
            BYTES.addAndGet(raw.length + 32L);
         } catch (IOException var9) {
            try {
               Files.deleteIfExists(part);
            } catch (IOException var8) {
            }

            return;
         }

         if (BYTES.get() > 268435456L) {
            sweep(root);
         }
      }
   }

   static String keyOf(
      Map<ProgramStage, IncludeExpander.ExpandedUnit> units,
      VertexInputs inputs,
      List<String> boundElements,
      AlphaTest alphaTest,
      boolean coverage,
      String program,
      Map<String, VolumeAtlas> volumes
   ) {
      if (directory == null) {
         return null;
      } else {
         MessageDigest digest = sha256();
         feed(digest, "velorium-translation-6");
         // The edition directory scopes this cache by build in the normal
         // install, but the -Dvelorium.translationDir install opens a fixed
         // directory shared across builds, so the key itself must also carry
         // the build: version plus the stamped build identity (a hash of the
         // compiled classes since 0.1.2), or a jar swap could serve modules
         // an older translator emitted.
         feed(digest, dev.velorium.Velorium.cacheVersion());
         String build = dev.velorium.Velorium.buildIdentity();
         if (!build.isEmpty()) {
            feed(digest, build);
         }

         feed(digest, GlslTranslator.emissionSwitches());
         feed(digest, VendorExtensions.key());

         for (Entry<String, String> define : EngineDefines.table(EngineDefines.machine()).entrySet()) {
            feed(digest, define.getKey());
            feed(digest, define.getValue());
         }

         feed(digest, inputs.name());
         feed(digest, program);
         feed(digest, alphaTest.function().name());
         digest.update(intBytes(Float.floatToIntBits(alphaTest.reference())));
         digest.update(new byte[]{(byte)(coverage ? 1 : 0)});
         digest.update(intBytes(boundElements.size()));

         for (String element : boundElements) {
            feed(digest, element);
         }

         digest.update(intBytes(volumes.size()));

         for (Entry<String, VolumeAtlas> volume : volumes.entrySet()) {
            feed(digest, volume.getKey());
            digest.update(intBytes(volume.getValue().width()));
            digest.update(intBytes(volume.getValue().height()));
            digest.update(intBytes(volume.getValue().depth()));
            digest.update(new byte[]{(byte)(volume.getValue().clamp() ? 1 : 0)});
         }

         for (ProgramStage stage : ProgramStage.values()) {
            IncludeExpander.ExpandedUnit unit = units.get(stage);
            if (unit != null) {
               feed(digest, stage.name());
               feed(digest, unit.entry());
               feed(digest, unit.version());
               feedLines(digest, unit.lines());
               byte[] live = unit.live().toByteArray();
               digest.update(intBytes(live.length));
               digest.update(live);
            }
         }

         return HexFormat.of().formatHex(digest.digest());
      }
   }

   private static byte[] deflate(byte[] blob) throws IOException {
      ByteArrayOutputStream packed = new ByteArrayOutputStream();
      Deflater deflater = new Deflater(1);

      try (DeflaterOutputStream out = new DeflaterOutputStream(packed, deflater)) {
         out.write(blob);
      } finally {
         deflater.end();
      }

      return packed.toByteArray();
   }

   private static byte[] inflate(byte[] raw, int length) throws IOException {
      ByteArrayOutputStream blob = new ByteArrayOutputStream();
      Inflater inflater = new Inflater();

      try (InflaterOutputStream out = new InflaterOutputStream(blob, inflater)) {
         out.write(raw, 0, length);
      } finally {
         inflater.end();
      }

      return blob.toByteArray();
   }

   private static boolean answersForItself(byte[] raw, int length) {
      MessageDigest digest = sha256();
      digest.update(raw, 0, length);
      return Arrays.equals(digest.digest(), 0, 32, raw, length, raw.length);
   }

   private static void feed(MessageDigest digest, String text) {
      // A shader file with no #version line expands to a unit whose version is
      // null; the key must still be computable for such a pack (0.1.8,
      // TRANSLATE-NOVER-1) instead of throwing the whole chain away.
      byte[] raw = (text == null ? "" : text).getBytes(StandardCharsets.UTF_8);
      digest.update(intBytes(raw.length));
      digest.update(raw);
   }

   private static void feedLines(MessageDigest digest, List<String> lines) {
      int length = Math.max(0, lines.size() - 1);

      for (String line : lines) {
         length += utf8Length(line);
      }

      digest.update(intBytes(length));

      for (int at = 0; at < lines.size(); at++) {
         if (at > 0) {
            digest.update((byte)10);
         }

         digest.update(lines.get(at).getBytes(StandardCharsets.UTF_8));
      }
   }

   private static int utf8Length(String text) {
      int length = 0;

      for (int at = 0; at < text.length(); at++) {
         char c = text.charAt(at);
         if (c < 128) {
            length++;
         } else if (c < 2048) {
            length += 2;
         } else if (Character.isHighSurrogate(c) && at + 1 < text.length() && Character.isLowSurrogate(text.charAt(at + 1))) {
            length += 4;
            at++;
         } else if (Character.isSurrogate(c)) {
            length++;
         } else {
            length += 3;
         }
      }

      return length;
   }

   private static byte[] intBytes(int value) {
      return new byte[]{(byte)(value >>> 24), (byte)(value >>> 16), (byte)(value >>> 8), (byte)value};
   }

   private static byte[] sha256(byte[] raw) {
      return sha256().digest(raw);
   }

   private static MessageDigest sha256() {
      try {
         return MessageDigest.getInstance("SHA-256");
      } catch (NoSuchAlgorithmException var1) {
         throw new IllegalStateException("SHA-256 is required of every Java runtime", var1);
      }
   }

   private static void move(Path part, Path file) throws IOException {
      try {
         Files.move(part, file, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException var3) {
         Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static void touch(Path file) {
      try {
         Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
      } catch (IOException var2) {
      }
   }

   private static void dropOtherEditions(Path root, Path mine, String family) throws IOException {
      List<Path> entries;
      try (Stream<Path> found = Files.list(root)) {
         entries = found.toList();
      }

      String kept = mine.getFileName().toString().equals(family) ? "" : newestSibling(entries, mine, family);

      for (Path entry : entries) {
         if (!entry.equals(mine) && !entry.getFileName().toString().equals(kept)) {
            dropTree(entry);
         }
      }
   }

   private static String newestSibling(List<Path> entries, Path mine, String family) throws IOException {
      String newest = "";
      long stamp = Long.MIN_VALUE;

      for (Path entry : entries) {
         String name = entry.getFileName().toString();
         if (!entry.equals(mine) && ofFamily(name, family)) {
            long when = Files.getLastModifiedTime(entry).toMillis();
            if (when > stamp) {
               stamp = when;
               newest = name;
            }
         }
      }

      return newest;
   }

   private static boolean ofFamily(String name, String family) {
      return name.equals(family) || name.startsWith(family + "_");
   }

   private static String plain(String text) {
      return text.replaceAll("[^A-Za-z0-9._-]", "_");
   }

   private static void dropTree(Path entry) throws IOException {
      try (Stream<Path> tree = Files.walk(entry)) {
         for (Path found : tree.sorted(Comparator.reverseOrder()).toList()) {
            Files.deleteIfExists(found);
         }
      }
   }

   private static List<TranslationCache.Blob> scan(Path root, boolean prunePartials) throws IOException {
      List<TranslationCache.Blob> blobs = new ArrayList<>();

      try (Stream<Path> entries = Files.list(root)) {
         for (Path entry : entries.toList()) {
            if (entry.getFileName().toString().endsWith(".part")) {
               if (prunePartials) {
                  Files.deleteIfExists(entry);
               }
            } else {
               try {
                  blobs.add(new TranslationCache.Blob(entry, Files.getLastModifiedTime(entry).toMillis(), Files.size(entry)));
               } catch (IOException var8) {
               }
            }
         }
      }

      blobs.sort(Comparator.comparingLong(TranslationCache.Blob::stamp));
      return blobs;
   }

   private static long total(List<TranslationCache.Blob> blobs) {
      long sum = 0L;

      for (TranslationCache.Blob blob : blobs) {
         sum += blob.size();
      }

      return sum;
   }

   private static void sweep(Path root) {
      synchronized (LOCK) {
         if (System.nanoTime() >= nextSweepNanos) {
            long total = BYTES.get();

            try {
               List<TranslationCache.Blob> blobs = scan(root, false);
               total = total(blobs);

               for (TranslationCache.Blob blob : blobs) {
                  if (total <= 201326592L) {
                     break;
                  }

                  Files.deleteIfExists(blob.path());
                  total -= blob.size();
               }
            } catch (IOException var12) {
               nextSweepNanos = System.nanoTime() + 60000000000L;
            } finally {
               BYTES.set(total);
            }
         }
      }
   }

   static {
      try {
         String outside = System.getProperty("velorium.translationDir", "");
         if (!outside.isEmpty()) {
            open(Path.of(outside).resolve("translations").resolve("outside-the-game"), "");
         }
      } catch (RuntimeException var1) {
         problem = var1.toString();
      }
   }

   private record Blob(Path path, long stamp, long size) {
   }
}
