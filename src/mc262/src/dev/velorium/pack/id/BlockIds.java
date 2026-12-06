package dev.velorium.pack.id;

import dev.velorium.pack.source.PropertiesFile;
import dev.velorium.pack.source.ShaderPackSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BlockIds {
   private static final Pattern RUN_ON = Pattern.compile("(?<=\\S)[ \\t]*(?=block\\.\\d)");
   private static final Pattern KEY = Pattern.compile("^\\s*block\\.(\\d+)\\s*$");
   private final List<BlockIds.Entry> entries;
   private final List<String> problems;

   private BlockIds(List<BlockIds.Entry> entries, List<String> problems) {
      this.entries = List.copyOf(entries);
      this.problems = List.copyOf(problems);
   }

   public static BlockIds read(ShaderPackSource source, Map<String, String> defines) throws IOException {
      PropertiesFile file = PropertiesFile.read(source, "block.properties");
      List<BlockIds.Entry> entries = new ArrayList<>();
      List<String> problems = new ArrayList<>();
      file.walk(defines, line -> {
         for (String statement : RUN_ON.split(line, -1)) {
            readStatement(statement, entries, problems);
         }
      });
      return new BlockIds(entries, problems);
   }

   private static void readStatement(String statement, List<BlockIds.Entry> entries, List<String> problems) {
      int equals = statement.indexOf(61);
      if (equals >= 0) {
         Matcher key = KEY.matcher(statement.substring(0, equals));
         if (key.matches()) {
            int id;
            try {
               id = Integer.parseInt(key.group(1));
            } catch (NumberFormatException var10) {
               problems.add("block." + key.group(1) + " is not a number this engine can hold");
               return;
            }

            for (String entry : statement.substring(equals + 1).trim().split("\\s+", -1)) {
               if (!entry.isEmpty()) {
                  parse(entry, id, entries, problems);
               }
            }
         }
      }
   }

   private static void parse(String entry, int id, List<BlockIds.Entry> entries, List<String> problems) {
      boolean tag = entry.startsWith("%");
      String[] parts = (tag ? entry.substring(1) : entry).split(":", 0);
      if (parts.length != 0 && !parts[0].isEmpty()) {
         String namespace = "minecraft";
         String path = parts[0];
         int from = 1;
         if (parts.length > 1 && !parts[1].contains("=")) {
            namespace = parts[0];
            path = parts[1];
            from = 2;
         }

         Map<String, String> predicates = new LinkedHashMap<>();

         for (int at = from; at < parts.length; at++) {
            int split = parts[at].indexOf(61);
            if (split < 0) {
               problems.add("block." + id + " lists '" + entry + "', where '" + parts[at] + "' is not a property filter of the form key=value");
            } else {
               predicates.put(parts[at].substring(0, split), parts[at].substring(split + 1));
            }
         }

         entries.add(new BlockIds.Entry(tag, namespace, path, predicates, id));
      } else {
         problems.add("block." + id + " lists '" + entry + "', which names nothing");
      }
   }

   public List<BlockIds.Entry> entries() {
      return this.entries;
   }

   public List<String> problems() {
      return this.problems;
   }

   public boolean isEmpty() {
      return this.entries.isEmpty();
   }

   public int highest() {
      return this.entries.stream().mapToInt(BlockIds.Entry::id).max().orElse(0);
   }

   public record Entry(boolean tag, String namespace, String path, Map<String, String> predicates, int id) {
      public Entry(boolean tag, String namespace, String path, Map<String, String> predicates, int id) {
         predicates = Map.copyOf(predicates);
         this.tag = tag;
         this.namespace = namespace;
         this.path = path;
         this.predicates = predicates;
         this.id = id;
      }

      public String name() {
         return this.namespace + ":" + this.path;
      }
   }
}
