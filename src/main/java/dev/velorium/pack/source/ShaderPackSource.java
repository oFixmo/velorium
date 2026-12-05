package dev.velorium.pack.source;

import dev.velorium.pack.option.OptionIndex;
import dev.velorium.pack.option.SettingSet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

public final class ShaderPackSource implements AutoCloseable {
   private static final Set<String> SOURCE_EXTENSIONS = Set.of("glsl", "fsh", "vsh", "gsh", "csh", "tcs", "tes", "inc", "settings");
   private static final String SHADERS_DIRECTORY = "shaders";
   private static final int SHADERS_SEARCH_DEPTH = 3;
   private static final long MAX_FILE_BYTES = 8388608L;
   private static final int BINARY_PROBE = 4096;
   private static final AtomicInteger OPENINGS = new AtomicInteger();
   private final String packName;
   private final Path shadersRoot;
   private final FileSystem ownedFileSystem;
   private final Map<String, Map<String, Path>> listingsByDirectory = new HashMap<>();
   private final Map<String, List<String>> linesByFile = new HashMap<>();
   private final Map<ShaderPackSource.Expansion, IncludeExpander.ExpandedUnit> expandedUnits = new HashMap<>();
   private final Map<Object, Object> derived = new HashMap<>();
   private int caseInsensitiveHits;

   private ShaderPackSource(String packName, Path shadersRoot, FileSystem ownedFileSystem) {
      this.packName = packName;
      this.shadersRoot = shadersRoot;
      this.ownedFileSystem = ownedFileSystem;
   }

   public static String nameOf(Path packPath) {
      Path name = packPath.getFileName();
      if (name == null) {
         return packPath.toString();
      } else {
         String text = name.toString();
         return !Files.isDirectory(packPath) && text.toLowerCase(Locale.ROOT).endsWith(".zip") ? text.substring(0, text.length() - 4) : text;
      }
   }

   public static int openings() {
      return OPENINGS.get();
   }

   public <T> T derived(Object key, ShaderPackSource.Derivation<T> compute) throws IOException {
      Object known = this.derived.get(key);
      if (known == null) {
         known = compute.read();
         this.derived.put(key, known);
      }

      return (T)known;
   }

   public OptionIndex options() throws IOException {
      return this.derived(OptionIndex.class, () -> {
         OptionIndex.Reader reader = new OptionIndex.Reader();

         for (Path file : this.sourceFiles()) {
            reader.read(this.rel(file), this.readLines(file));
         }

         return reader.index();
      });
   }

   public static ShaderPackSource open(Path packPath) throws IOException {
      OPENINGS.incrementAndGet();
      if (Files.isDirectory(packPath)) {
         return new ShaderPackSource(nameOf(packPath), findShadersRoot(packPath), null);
      } else {
         String fileName = packPath.getFileName() == null ? "" : packPath.getFileName().toString();
         if (!fileName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new IOException("A shader pack is either a directory or a .zip, and " + fileName + " is neither");
         } else {
            FileSystem zip = FileSystems.newFileSystem(packPath);

            try {
               return new ShaderPackSource(nameOf(packPath), findShadersRoot(zip.getPath("/")), zip);
            } catch (RuntimeException | IOException var4) {
               zip.close();
               throw var4;
            }
         }
      }
   }

   private static Path findShadersRoot(Path root) throws IOException {
      Path direct = root.resolve("shaders");
      if (Files.isDirectory(direct)) {
         return direct;
      } else {
         Path var3;
         try (Stream<Path> tree = Files.walk(root, 3)) {
            var3 = tree.filter(x$0 -> Files.isDirectory(x$0))
               .filter(path -> path.getFileName() != null && path.getFileName().toString().equals("shaders"))
               .min(Comparator.comparing(Path::toString))
               .orElseThrow(() -> new IOException("No shaders directory in this pack"));
         }

         return var3;
      }
   }

   public String packName() {
      return this.packName;
   }

   public boolean isZip() {
      return this.ownedFileSystem != null;
   }

   public int caseInsensitiveHits() {
      return this.caseInsensitiveHits;
   }

   public String rel(Path file) {
      return this.shadersRoot.relativize(file).toString().replace('\\', '/');
   }

   public List<Path> sourceFiles() throws IOException {
      List var3;
      try (Stream<Path> tree = Files.walk(this.shadersRoot)) {
         List<Path> files = new ArrayList<>(tree.filter(x$0 -> Files.isRegularFile(x$0)).filter(path -> SOURCE_EXTENSIONS.contains(extensionOf(path))).toList());
         files.sort(Comparator.comparing(this::rel));
         var3 = List.copyOf(files);
      }

      return var3;
   }

   public List<Path> otherFiles() throws IOException {
      Set<Path> sources = Set.copyOf(this.sourceFiles());

      List var4;
      try (Stream<Path> tree = Files.walk(this.shadersRoot)) {
         List<Path> files = new ArrayList<>(
            tree.filter(x$0 -> Files.isRegularFile(x$0)).filter(path -> !sources.contains(path)).filter(this::withinCeiling).toList()
         );
         files.sort(Comparator.comparing(this::rel));
         var4 = List.copyOf(files);
      }

      return var4;
   }

   public String searchableText(Path file) throws IOException {
      String var13;
      try (InputStream in = Files.newInputStream(file)) {
         byte[] head = in.readNBytes(4096);

         for (byte b : head) {
            if (b == 0) {
               return "";
            }
         }

         byte[] rest = in.readAllBytes();
         StringBuilder text = new StringBuilder(head.length + rest.length);
         text.append(new String(head, StandardCharsets.ISO_8859_1));
         text.append(new String(rest, StandardCharsets.ISO_8859_1));
         var13 = text.toString();
      }

      return var13;
   }

   private boolean withinCeiling(Path file) {
      try {
         return Files.size(file) <= 8388608L;
      } catch (IOException var3) {
         return false;
      }
   }

   private static String extensionOf(Path path) {
      Path name = path.getFileName();
      if (name == null) {
         return "";
      } else {
         String text = name.toString();
         int dot = text.lastIndexOf(46);
         return dot < 0 ? "" : text.substring(dot + 1).toLowerCase(Locale.ROOT);
      }
   }

   public List<String> readLines(Path file) throws IOException {
      String relative = this.rel(file);
      List<String> known = this.linesByFile.get(relative);
      if (known != null) {
         return known;
      } else {
         long size = Files.size(file);
         if (size > 8388608L) {
            throw new IOException(relative + " is " + size + " bytes, past the 8388608 a shader source is allowed");
         } else {
            CharsetDecoder decoder = StandardCharsets.UTF_8
               .newDecoder()
               .onMalformedInput(CodingErrorAction.REPLACE)
               .onUnmappableCharacter(CodingErrorAction.REPLACE);
            CharBuffer decoded = decoder.decode(ByteBuffer.wrap(Files.readAllBytes(file)));
            String text = decoded.toString();
            if (!text.isEmpty() && text.charAt(0) == '\ufeff') {
               text = text.substring(1);
            }

            List<String> lines = List.of(text.split("\r\n|\n|\r", -1));
            this.linesByFile.put(relative, lines);
            return lines;
         }
      }
   }

   Optional<IncludeExpander.ExpandedUnit> expandedUnit(SettingSet settings, String entry) {
      return Optional.ofNullable(this.expandedUnits.get(new ShaderPackSource.Expansion(settings, entry)));
   }

   void rememberUnit(SettingSet settings, String entry, IncludeExpander.ExpandedUnit unit) {
      this.expandedUnits.put(new ShaderPackSource.Expansion(settings, entry), unit);
   }

   public Optional<Path> resolveInsideShaders(String spec) {
      return this.resolveAgainst(this.shadersRoot, withoutLeadingSlash(spec));
   }

   private static String withoutLeadingSlash(String spec) {
      return spec.replaceAll("^/+", "");
   }

   public Optional<Path> resolveRelativeTo(Path fromFile, String spec) {
      Path parent = fromFile.getParent();
      return parent == null ? Optional.empty() : this.resolveAgainst(parent, spec);
   }

   private Optional<Path> resolveAgainst(Path base, String spec) {
      Optional<Path> target = this.confine(base, spec);
      if (target.isEmpty()) {
         return Optional.empty();
      } else {
         return Files.isRegularFile(target.get()) ? target : this.resolveIgnoringCase(target.get());
      }
   }

   private Optional<Path> confine(Path base, String spec) {
      Path target;
      try {
         target = base.resolve(spec).normalize();
      } catch (RuntimeException var5) {
         return Optional.empty();
      }

      return target.startsWith(this.shadersRoot) ? Optional.of(target) : Optional.empty();
   }

   public boolean insidePack(String relative) {
      return this.confine(this.shadersRoot, withoutLeadingSlash(relative)).isPresent();
   }

   private Optional<Path> resolveIgnoringCase(Path target) {
      Path parent = target.getParent();
      Path name = target.getFileName();
      if (parent != null && name != null && Files.isDirectory(parent)) {
         Map<String, Path> listing = this.listingsByDirectory.computeIfAbsent(this.rel(parent), var1x -> listing(parent));
         Path found = listing.get(name.toString().toLowerCase(Locale.ROOT));
         if (found == null) {
            return Optional.empty();
         } else {
            this.caseInsensitiveHits++;
            return Optional.of(found);
         }
      } else {
         return Optional.empty();
      }
   }

   private static Map<String, Path> listing(Path directory) {
      Map<String, Path> byLowerName = new HashMap<>();

      try {
         try (Stream<Path> entries = Files.list(directory)) {
            entries.filter(x$0 -> Files.isRegularFile(x$0)).forEach(entry -> {
               Path name = entry.getFileName();
               if (name != null) {
                  byLowerName.putIfAbsent(name.toString().toLowerCase(Locale.ROOT), entry);
               }
            });
         }

         return byLowerName;
      } catch (IOException var7) {
         return Map.of();
      }
   }

   public List<String> topLevelDirectories() throws IOException {
      List var2;
      try (Stream<Path> entries = Files.list(this.shadersRoot)) {
         var2 = entries.filter(x$0 -> Files.isDirectory(x$0)).map(this::rel).sorted().toList();
      }

      return var2;
   }

   public Optional<Path> file(String relative) {
      return this.resolveInsideShaders(relative);
   }

   public long size(Path file) throws IOException {
      return Files.size(file);
   }

   public byte[] head(Path file, long wanted) throws IOException {
      if (wanted >= 0L && wanted <= 2147483647L) {
         byte[] var6;
         try (InputStream in = Files.newInputStream(file)) {
            byte[] read = in.readNBytes((int)wanted);
            if (read.length < wanted) {
               throw new IOException(this.rel(file) + " holds " + read.length + " bytes where the declaration asks for " + wanted);
            }

            var6 = read;
         }

         return var6;
      } else {
         throw new IOException(this.rel(file) + " is asked for " + wanted + " bytes, which is not a length anything here can hold");
      }
   }

   public byte[] bytes(Path file) throws IOException {
      long size = Files.size(file);
      if (size > 8388608L) {
         throw new IOException(this.rel(file) + " is " + size + " bytes, past the 8388608 a pack file is allowed");
      } else {
         return Files.readAllBytes(file);
      }
   }

   void forgetDerived() {
      this.derived.clear();
   }

   int filesRead() {
      return this.linesByFile.size();
   }

   int unitsFlattened() {
      return this.expandedUnits.size();
   }

   @Override
   public void close() throws IOException {
      this.linesByFile.clear();
      this.expandedUnits.clear();
      this.derived.clear();
      if (this.ownedFileSystem != null) {
         this.ownedFileSystem.close();
      }
   }

   public interface Derivation<T> {
      T read() throws IOException;
   }

   private record Expansion(SettingSet settings, String entry) {
   }
}
