package dev.velorium.cache;

import dev.velorium.Velorium;
import dev.velorium.render.PackNames;
import dev.velorium.render.RawLocals;
import dev.velorium.render.SamplerReach;
import dev.velorium.render.ShaderDebugInfo;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.lwjgl.Version;
import org.lwjgl.system.MemoryUtil;

public final class ModuleCache {
   private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("velorium.moduleCache", "true"));
   private static final int MAGIC = 119734787;
   private static final int SHORTEST = 20;
   private static final int DIGEST_BYTES = 32;
   private static final long MOST_BYTES = 67108864L;
   public static final int MIN_CEILING_MIB = 128;
   public static final int MAX_CEILING_MIB = 2048;
   public static final int DEFAULT_CEILING_MIB = 512;
   public static final int CEILING_STEP_MIB = 128;
   private static final String CEILING_FILE = "module-cache-ceiling.txt";
   private static volatile int ceilingMib = 512;
   private static volatile boolean ceilingLoaded;
   private static final long SWEEP_BACKOFF_NANOS = 60000000000L;
   private static final String FORMAT = "velorium-module-26.3-1";
   private static final String FOLDER = "modules";
   private static final String EDITION_SEPARATOR = "+";
   private static final int NAMED_MISSES = 12;
   private static final List<String> BUILT_NAMES = new ArrayList<>();
   private static final String SUFFIX = ".mod";
   private static final String PART_SUFFIX = ".part";
   private static final long QUIET_NANOS = 2000000000L;
   private static final AtomicLong SERVED = new AtomicLong();
   private static final AtomicLong COMPILED = new AtomicLong();
   private static final AtomicLong SERVED_SINCE_LAUNCH = new AtomicLong();
   private static final AtomicLong COMPILED_SINCE_LAUNCH = new AtomicLong();
   private static final AtomicLong BYTES = new AtomicLong();
   private static final Object LOCK = new Object();
   @Nullable
   private static volatile Path directory;
   private static volatile boolean unavailable;
   private static volatile long lastUnitNanos;
   private static volatile long nextSweepNanos;
   private static volatile boolean saidAboutReading;
   private static volatile boolean saidAboutStoring;
   private static volatile boolean saidAboutWriting;

   private ModuleCache() {
   }

   public static int ceilingMib() {
      if (!ceilingLoaded) {
         loadCeiling();
      }

      return ceilingMib;
   }

   public static void setCeilingMib(int mib) {
      int asked = snapCeiling(mib);
      writeCeiling(asked);
      ceilingMib = asked;
      ceilingLoaded = true;
      nextSweepNanos = 0L;
      Path root = directory;
      if (root != null && BYTES.get() > bytesOf(asked)) {
         sweep(root);
      }
   }

   private static void loadCeiling() {
      synchronized (LOCK) {
         if (!ceilingLoaded) {
            ceilingMib = readCeilingFile();
            ceilingLoaded = true;
         }
      }
   }

   private static int readCeilingFile() {
      Path file;
      try {
         file = Velorium.platform().gameDirectory().resolve("velorium").resolve("module-cache-ceiling.txt");
      } catch (RuntimeException var4) {
         return 512;
      }

      try {
         if (!Files.isRegularFile(file)) {
            return 512;
         } else {
            String text = Files.readString(file, StandardCharsets.UTF_8).trim();
            return snapCeiling(Integer.parseInt(text));
         }
      } catch (NumberFormatException var2) {
         Velorium.logger().warn("velorium/{} is not a size in mebibytes, so the default {} is used", "module-cache-ceiling.txt", 512);
         return 512;
      } catch (RuntimeException | IOException var3) {
         return 512;
      }
   }

   private static void writeCeiling(int mib) {
      try {
         Path file = Velorium.platform().gameDirectory().resolve("velorium").resolve("module-cache-ceiling.txt");
         Files.createDirectories(file.getParent());
         Files.writeString(file, mib + "\n", StandardCharsets.UTF_8);
      } catch (RuntimeException | IOException var2) {
         Velorium.logger().error("Velorium could not write the module cache ceiling to velorium/{}", "module-cache-ceiling.txt", var2);
      }
   }

   private static int snapCeiling(int asked) {
      int clamped = Math.clamp((long)asked, 128, 2048);
      int steps = (clamped - 128 + 64) / 128;
      return Math.clamp((long)(128 + steps * 128), 128, 2048);
   }

   private static long bytesOf(int mib) {
      return mib * 1024L * 1024L;
   }

   private static long ceilingBytes() {
      return bytesOf(ceilingMib());
   }

   private static long sweepTarget() {
      return ceilingBytes() / 4L * 3L;
   }

   @Nullable
   public static String keyOf(String source, String stage, String defines) {
      if (directory() != null && !source.contains("#include")) {
         MessageDigest digest = sha256();
         feed(digest, "velorium-module-26.3-1");
         feed(digest, Velorium.cacheVersion());
         String build = Velorium.buildIdentity();
         if (!build.isEmpty()) {
            feed(digest, build);
         }

         feed(digest, Velorium.platform().minecraftVersion());
         feed(digest, Velorium.platform().loaderName());
         feed(digest, Velorium.platform().loaderVersion());
         feed(digest, Version.getVersion());
         feed(digest, RawLocals.cacheWord());
         feed(digest, "locals-2");
         feed(digest, ShaderDebugInfo.cacheWord());
         feed(digest, PackNames.cacheWord());
         feed(digest, stage);
         feed(digest, defines);
         feed(digest, source);
         return HexFormat.of().formatHex(digest.digest());
      } else {
         return null;
      }
   }

   @Nullable
   public static ByteBuffer lookup(@Nullable String key) {
      Path root = directory();
      if (key != null && root != null) {
         Path file = root.resolve(key + ".mod");

         byte[] raw;
         try {
            if (Files.size(file) > 67108864L) {
               sayAboutReading("a stored module is larger than any module is");
               return null;
            }

            raw = Files.readAllBytes(file);
         } catch (IOException var6) {
            return null;
         } catch (OutOfMemoryError var7) {
            sayAboutReading("there was no room to read a stored module");
            return null;
         }

         int length = raw.length - 32;
         if (length > 0 && answersForItself(raw, length)) {
            ByteBuffer spirv = rebuild(raw, length);
            if (spirv == null) {
               return null;
            } else {
               touch(file);
               SERVED.incrementAndGet();
               SERVED_SINCE_LAUNCH.incrementAndGet();
               lastUnitNanos = System.nanoTime();
               return spirv;
            }
         } else {
            sayAboutReading("a stored module did not answer for its own bytes");
            return null;
         }
      } else {
         return null;
      }
   }

   private static boolean answersForItself(byte[] raw, int length) {
      MessageDigest digest = sha256();
      digest.update(raw, 0, length);
      return Arrays.equals(digest.digest(), 0, 32, raw, length, raw.length);
   }

   @Nullable
   private static ByteBuffer rebuild(byte[] raw, int length) {
      ByteBuffer spirv = null;

      try {
         ByteBuffer var6;
         try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw, 0, length))) {
            int size = in.readInt();
            if (size < 20 || size % 4 != 0 || size > length) {
               throw new IOException("a stored module claims " + size + " bytes of SPIR-V");
            }

            byte[] words = new byte[size];
            in.readFully(words);
            if (ByteBuffer.wrap(words).order(ByteOrder.nativeOrder()).getInt(0) != 119734787) {
               throw new IOException("a stored module does not open on the SPIR-V magic word");
            }

            spirv = MemoryUtil.memAlloc(size);
            spirv.put(words);
            spirv.flip();
            var6 = spirv;
         }

         return var6;
      } catch (RuntimeException | OutOfMemoryError | IOException var9) {
         if (spirv != null) {
            MemoryUtil.memFree(spirv);
         }

         sayAboutReading("a stored module could not be read back (" + var9 + ")");
         return null;
      }
   }

   public static void building(String filename) {
      COMPILED.incrementAndGet();
      COMPILED_SINCE_LAUNCH.incrementAndGet();
      lastUnitNanos = System.nanoTime();
      synchronized (BUILT_NAMES) {
         if (BUILT_NAMES.size() < 12) {
            BUILT_NAMES.add(filename);
         }
      }
   }

   public static void store(@Nullable String key, ByteBuffer spirv) {
      Path root = directory();
      if (key != null && root != null) {
         byte[] raw;
         try {
            raw = describe(spirv);
         } catch (RuntimeException | IOException var10) {
            sayAboutStoring("a module could not be written down (" + var10 + ")");
            return;
         }

         Path file = root.resolve(key + ".mod");
         Path part = root.resolve(key + "-" + Long.toHexString(Thread.currentThread().threadId()) + ".part");

         try {
            Files.write(part, raw);
            Files.write(part, sha256(raw), StandardOpenOption.APPEND);
            move(part, file);
            BYTES.addAndGet(raw.length + 32L);
         } catch (IOException var9) {
            sayAboutWriting("a module could not be stored", var9);

            try {
               Files.deleteIfExists(part);
            } catch (IOException var8) {
            }

            return;
         }

         if (BYTES.get() > ceilingBytes()) {
            sweep(root);
         }
      }
   }

   private static byte[] describe(ByteBuffer spirv) throws IOException {
      ByteBuffer view = spirv.duplicate();
      byte[] words = new byte[view.remaining()];
      view.get(words);
      ByteBuffer raw = ByteBuffer.allocate(4 + words.length);
      raw.putInt(words.length).put(words);
      return raw.array();
   }

   public static void say() {
      if (SERVED.get() != 0L || COMPILED.get() != 0L) {
         if (System.nanoTime() - lastUnitNanos >= 2000000000L) {
            long hits = SERVED.getAndSet(0L);
            long misses = COMPILED.getAndSet(0L);
            List<String> named;
            synchronized (BUILT_NAMES) {
               named = List.copyOf(BUILT_NAMES);
               BUILT_NAMES.clear();
            }

            if (!ENABLED) {
               Velorium.logger()
                  .info("Module cache off, so all {} units of this load were compiled ({} since this launch)", misses, COMPILED_SINCE_LAUNCH.get());
               RawLocals.say(misses);
               PackNames.say(misses);
               SamplerReach.say(misses);
            } else {
               Path root = directory;
               Velorium.logger()
                  .info(
                     "Module cache: {} units served, {} built by the compiler, {} and {} since this launch, {} MB in {}",
                     new Object[]{
                        hits, misses, SERVED_SINCE_LAUNCH.get(), COMPILED_SINCE_LAUNCH.get(), megabytes(BYTES.get()), root == null ? "nowhere" : root
                     }
                  );
               if (misses > 0L && hits > 0L) {
                  Velorium.logger()
                     .info("The {} built this load {}: {}", new Object[]{misses, misses > named.size() ? "begin with" : "are", String.join(", ", named)});
               }

               RawLocals.say(misses);
               PackNames.say(misses);
               SamplerReach.say(misses);
            }
         }
      }
   }

   @Nullable
   private static Path directory() {
      if (ENABLED && !unavailable) {
         Path known = directory;
         if (known != null) {
            return known;
         } else {
            synchronized (LOCK) {
               if (directory == null && !unavailable) {
                  open();
               }

               return directory;
            }
         }
      } else {
         return null;
      }
   }

   private static void open() {
      try {
         Path root = Velorium.platform().gameDirectory().resolve("velorium").resolve("modules");
         Path mine = root.resolve(Velorium.cacheEdition());
         Files.createDirectories(mine);
         touch(mine);
         dropOtherEditions(root, mine, Velorium.cacheEditionFamily());
         BYTES.set(total(scan(mine, true)));
         directory = mine;
      } catch (RuntimeException | IOException var2) {
         unavailable = true;
         Velorium.logger().warn("No module cache this run, so every shader is compiled: {}", var2.toString());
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
      return name.equals(family) || name.startsWith(family + "+");
   }

   private static void dropTree(Path entry) throws IOException {
      try (Stream<Path> tree = Files.walk(entry)) {
         for (Path found : tree.sorted(Comparator.reverseOrder()).toList()) {
            Files.deleteIfExists(found);
         }
      }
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

   private static void feed(MessageDigest digest, String text) {
      byte[] raw = text.getBytes(StandardCharsets.UTF_8);
      digest.update(new byte[]{(byte)(raw.length >>> 24), (byte)(raw.length >>> 16), (byte)(raw.length >>> 8), (byte)raw.length});
      digest.update(raw);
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

   private static List<ModuleCache.Unit> scan(Path root, boolean prunePartials) throws IOException {
      List<ModuleCache.Unit> units = new ArrayList<>();

      try (Stream<Path> entries = Files.list(root)) {
         for (Path entry : entries.toList()) {
            if (entry.getFileName().toString().endsWith(".part")) {
               if (prunePartials) {
                  Files.deleteIfExists(entry);
               }
            } else {
               try {
                  units.add(new ModuleCache.Unit(entry, Files.getLastModifiedTime(entry).toMillis(), Files.size(entry)));
               } catch (IOException var8) {
               }
            }
         }
      }

      units.sort(Comparator.comparingLong(ModuleCache.Unit::stamp));
      return units;
   }

   private static long total(List<ModuleCache.Unit> units) {
      long sum = 0L;

      for (ModuleCache.Unit unit : units) {
         sum += unit.size();
      }

      return sum;
   }

   private static void sweep(Path root) {
      synchronized (LOCK) {
         if (System.nanoTime() >= nextSweepNanos) {
            long total = BYTES.get();

            try {
               List<ModuleCache.Unit> units = scan(root, false);
               total = total(units);
               long before = total;

               for (ModuleCache.Unit unit : units) {
                  if (total <= sweepTarget()) {
                     break;
                  }

                  Files.deleteIfExists(unit.path());
                  total -= unit.size();
               }

               if (total < before) {
                  Velorium.logger()
                     .info("The module cache went over its ceiling, so the units nothing has asked for lately were dropped, {} MB left", megabytes(total));
               }
            } catch (IOException var14) {
               sayAboutWriting("the cache could not be swept", var14);
            } finally {
               BYTES.set(total);
               if (total > ceilingBytes()) {
                  nextSweepNanos = System.nanoTime() + 60000000000L;
               }
            }
         }
      }
   }

   private static void sayAboutReading(String what) {
      if (!saidAboutReading) {
         saidAboutReading = true;
         Velorium.logger().warn("In the module cache, {}, so it was compiled instead. Said once a run: nothing about it stops a pack loading", what);
      }
   }

   private static void sayAboutStoring(String what) {
      if (!saidAboutStoring) {
         saidAboutStoring = true;
         Velorium.logger()
            .warn("In the module cache, {}, so it was used and not kept. Said once a run: the next load compiles it again and nothing else changes", what);
      }
   }

   private static void sayAboutWriting(String what, IOException cause) {
      if (!saidAboutWriting) {
         saidAboutWriting = true;
         Velorium.logger()
            .warn("In the module cache, {}: {}. Said once a run: the next load pays for the compile again and nothing else changes", what, cause.toString());
      }
   }

   private static String megabytes(long amount) {
      return String.format(Locale.ROOT, "%.1f", amount / 1048576.0);
   }

   private record Unit(Path path, long stamp, long size) {
   }
}
