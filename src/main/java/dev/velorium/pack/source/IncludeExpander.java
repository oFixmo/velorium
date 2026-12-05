package dev.velorium.pack.source;

import dev.velorium.glsl.CompilerMacros;
import dev.velorium.glsl.LoadClock;
import dev.velorium.pack.model.ProgramStage;
import dev.velorium.pack.option.OptionRewriter;
import dev.velorium.pack.option.SettingSet;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class IncludeExpander {
   private static final int MAX_DEPTH = 32;
   private static final int MAX_FILES = 20000;
   private static final int MAX_LINES = 400000;
   private static final int MAX_CHARACTERS = 4000000;
   private static final Pattern INCLUDE = Pattern.compile("^\\s*#\\s*include\\s+[<\"](.+?)[>\"].*$");
   private static final Pattern IF_DEFINED = Pattern.compile("^(\\s*)#\\s*(ifdef|ifndef)\\b(.*)$");
   static final Pattern DEFINED_NAME = Pattern.compile("^\\s+([A-Za-z_]\\w*)(.*)$");
   private static final Pattern IF = Pattern.compile("^(\\s*)#\\s*if\\b(.*)$");
   private static final Pattern ELIF = Pattern.compile("^(\\s*)#\\s*elif\\b(.*)$");
   private static final Pattern ELSE = Pattern.compile("^\\s*#\\s*else\\b.*$");
   private static final Pattern ENDIF = Pattern.compile("^\\s*#\\s*endif\\b.*$");
   private static final Pattern DEFINE = Pattern.compile("^\\s*#\\s*define\\s+([A-Za-z_]\\w*)\\s*(.*)$");
   private static final Pattern UNDEF = Pattern.compile("^\\s*#\\s*undef\\s+([A-Za-z_]\\w*).*$");
   private static final Pattern VERSION = Pattern.compile("^\\s*#\\s*version\\s+(.*)$");
   private static final Pattern ERROR = Pattern.compile("^\\s*#\\s*error\\b.*$");
   private static final Pattern LINE_COMMENT = Pattern.compile("//.*");
   private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/");
   private final ShaderPackSource source;
   private final SettingSet settings;
   private final boolean partOfALoad;
   private final Set<String> loose = new LinkedHashSet<>();

   public IncludeExpander(ShaderPackSource source, SettingSet settings) {
      this(source, settings, true);
   }

   private IncludeExpander(ShaderPackSource source, SettingSet settings, boolean partOfALoad) {
      this.source = source;
      this.settings = settings;
      this.partOfALoad = partOfALoad;
   }

   public static IncludeExpander forTheReport(ShaderPackSource source, SettingSet settings) {
      return new IncludeExpander(source, settings, false);
   }

   public IncludeExpander.ExpandedUnit expand(Path entry) throws IOException {
      String relative = this.source.rel(entry);
      if (this.partOfALoad) {
         Optional<IncludeExpander.ExpandedUnit> known = this.source.expandedUnit(this.settings, relative);
         if (known.isPresent()) {
            LoadClock.expansionServed();
            return known.get();
         }
      }

      long began = System.nanoTime();
      IncludeExpander.State state = new IncludeExpander.State(this.startingDefines(relative), this.loose);
      this.expandFile(entry, 0, state);
      IncludeExpander.ExpandedUnit unit = new IncludeExpander.ExpandedUnit(
         relative, List.copyOf(state.output), state.version, state.toStats(), state.live, state.defines
      );
      if (this.partOfALoad) {
         LoadClock.expansion(System.nanoTime() - began);
         this.source.rememberUnit(this.settings, relative, unit);
      }

      return unit;
   }

   private Map<String, String> startingDefines(String relative) {
      Map<String, String> defines = new LinkedHashMap<>();
      ProgramStage.ofFile(relative).ifPresent(stage -> defines.putAll(CompilerMacros.definedIn(stage)));
      defines.putAll(this.settings.unitDefines());
      return defines;
   }

   public List<String> looseDirectives() {
      return List.copyOf(this.loose);
   }

   private void expandFile(Path file, int depth, IncludeExpander.State state) throws IOException {
      String relative = this.source.rel(file);
      state.maxDepth = Math.max(state.maxDepth, depth);
      if (depth > 32) {
         state.tooDeep++;
         state.emit("#error include nesting too deep at " + relative, true);
      } else if (++state.filesExpanded > 20000 || state.overBudget()) {
         state.giveUp(relative);
      } else if (!state.onPath.add(relative)) {
         state.cycles++;
         state.emit("#error include cycle at " + relative, true);
      } else {
         if (!state.everSeen.add(relative)) {
            state.duplicates++;
         }

         ConditionStack conditions = new ConditionStack();

         for (IncludeExpander.Logical logical : this.logicalLines(file)) {
            if (state.overBudget()) {
               state.giveUp(relative);
               break;
            }

            String line = logical.text();
            if (state.inBlockComment && !INCLUDE.matcher(line).matches()) {
               String settled = conditions.active() ? OptionRewriter.apply(line, this.settings.chosen(), this.settings.scale()) : line;
               if (settled.equals(line)) {
                  state.emit(logical.physical(), conditions.active());
               } else {
                  state.emit(settled, true);
               }
            } else {
               String directive = this.handleCondition(logical, relative, conditions, state);
               if (directive != null) {
                  if (directive.equals(line)) {
                     state.emit(logical.physical(), true);
                  } else {
                     state.emit(directive, true);
                  }
               } else if (ERROR.matcher(line).matches()) {
                  report(conditions, state, relative, logical, "the reference only logs it, so it is not written out");
                  state.emit(
                     BlockComments.openAfter(line, false) ? "/* error not written out */ /*" : "// error not written out: " + line.trim(), conditions.active()
                  );
               } else {
                  Matcher include = INCLUDE.matcher(line);
                  if (include.matches()) {
                     state.seen++;
                     if (conditions.active()) {
                        this.follow(file, include.group(1), depth, state);
                     } else {
                        state.skipped++;
                        state.emit("// include not taken: " + include.group(1), false);
                     }
                  } else if (!conditions.active()) {
                     state.emit(logical.physical(), false);
                  } else {
                     Matcher version = VERSION.matcher(line);
                     if (version.matches()) {
                        if (state.version == null) {
                           state.version = LINE_COMMENT.matcher(version.group(1)).replaceAll("").trim();
                           state.emit(logical.physical(), true);
                        }
                     } else {
                        String tracked = this.track(line, state);
                        if (tracked.equals(line)) {
                           state.emit(logical.physical(), true);
                        } else {
                           state.emit(tracked, true);
                        }
                     }
                  }
               }
            }
         }

         for (int open = conditions.unclosedRewritten(); open > 0; open--) {
            state.emit("#endif", true);
            state.openInOutput--;
         }

         state.onPath.remove(relative);
      }
   }

   private List<IncludeExpander.Logical> logicalLines(Path file) throws IOException {
      return !this.partOfALoad
         ? logicalLines(this.source.readLines(file))
         : this.source.derived(new IncludeExpander.LogicalLinesOf(file), () -> logicalLines(this.source.readLines(file)));
   }

   private static List<IncludeExpander.Logical> logicalLines(List<String> lines) {
      List<IncludeExpander.Logical> logical = new ArrayList<>(lines.size());
      StringBuilder joined = new StringBuilder();
      List<String> physical = new ArrayList<>();
      int number = 1;

      for (String line : lines) {
         physical.add(line);
         if (line.endsWith("\\")) {
            joined.append(line, 0, line.length() - 1);
         } else {
            joined.append(line);
            logical.add(new IncludeExpander.Logical(joined.toString(), number, List.copyOf(physical)));
            number += physical.size();
            joined.setLength(0);
            physical.clear();
         }
      }

      if (!physical.isEmpty()) {
         logical.add(new IncludeExpander.Logical(joined.toString(), number, List.copyOf(physical)));
      }

      return logical;
   }

   private String handleCondition(IncludeExpander.Logical logical, String relative, ConditionStack conditions, IncludeExpander.State state) {
      String line = logical.text();
      Matcher ifDefined = IF_DEFINED.matcher(line);
      if (ifDefined.matches()) {
         state.conditionals++;
         state.openInOutput++;
         return this.defined(logical, relative, ifDefined, conditions, state);
      } else {
         Matcher iff = IF.matcher(line);
         if (iff.matches()) {
            state.conditionals++;
            state.openInOutput++;
            if (!beyondComments(iff.group(2)).isEmpty()) {
               String written = this.rewritten(iff.group(2), state);
               if (written != null) {
                  conditions.rewrittenIfDirective(written.equals("1"));
                  return iff.group(1) + "#if " + written;
               } else {
                  conditions.ifDirective(() -> this.decide(iff.group(2), state));
                  return line;
               }
            } else {
               report(conditions, state, relative, logical, "no expression follows it, so the group it opens is not taken");
               conditions.rewrittenIfDirective(false);
               return iff.group(1) + "#if 0";
            }
         } else {
            Matcher elif = ELIF.matcher(line);
            if (elif.matches()) {
               state.conditionals++;
               if (state.openInOutput == 0) {
                  return unopened(conditions, state, relative, logical);
               } else if (!beyondComments(elif.group(2)).isEmpty()) {
                  String written = this.rewritten(elif.group(2), state);
                  if (written != null) {
                     conditions.rewrittenElifDirective(written.equals("1"));
                     return elif.group(1) + "#elif " + written;
                  } else {
                     conditions.elifDirective(() -> this.decide(elif.group(2), state));
                     return line;
                  }
               } else {
                  report(conditions, state, relative, logical, "no expression follows it, so the branch it opens is not taken");
                  conditions.elifDirective(() -> false);
                  return elif.group(1) + "#elif 0";
               }
            } else if (ELSE.matcher(line).matches()) {
               if (state.openInOutput == 0) {
                  return unopened(conditions, state, relative, logical);
               } else {
                  conditions.elseDirective();
                  return line;
               }
            } else if (ENDIF.matcher(line).matches()) {
               if (state.openInOutput == 0) {
                  return unopened(conditions, state, relative, logical);
               } else {
                  state.openInOutput--;
                  conditions.endifDirective();
                  return line;
               }
            } else {
               return null;
            }
         }
      }
   }

   private static String unopened(ConditionStack conditions, IncludeExpander.State state, String relative, IncludeExpander.Logical logical) {
      report(conditions, state, relative, logical, "nothing is open for it to close, so it is not written out");
      return "// no conditional is open here: " + logical.text().trim();
   }

   private static void report(ConditionStack conditions, IncludeExpander.State state, String relative, IncludeExpander.Logical logical, String decided) {
      if (conditions.active()) {
         state.loose(relative, logical, decided);
      }
   }

   private String defined(IncludeExpander.Logical logical, String relative, Matcher ifDefined, ConditionStack conditions, IncludeExpander.State state) {
      String indent = ifDefined.group(1);
      String keyword = ifDefined.group(2);
      Matcher name = DEFINED_NAME.matcher(ifDefined.group(3));
      if (!name.matches()) {
         report(conditions, state, relative, logical, "nothing that can name a setting follows it, so the group it opens is taken");
         conditions.rewrittenIfDirective(true);
         return indent + "#if 1";
      } else {
         boolean defined = state.defines.containsKey(name.group(1));
         conditions.ifDirective(keyword.equals("ifdef") == defined);
         if (beyondComments(name.group(2)).isEmpty()) {
            return logical.text();
         } else {
            report(conditions, state, relative, logical, "only " + name.group(1) + " is read");
            return indent + "#" + keyword + " " + name.group(1);
         }
      }
   }

   private static String beyondComments(String tail) {
      String code = BLOCK_COMMENT.matcher(tail).replaceAll(" ");
      int line = code.indexOf("//");
      int unterminated = code.indexOf("/*");
      if (line >= 0) {
         code = code.substring(0, line);
      }

      if (unterminated >= 0 && (line < 0 || unterminated < line)) {
         code = code.substring(0, unterminated);
      }

      return code.trim();
   }

   private boolean decide(String expression, IncludeExpander.State state) {
      Optional<Boolean> value = PreprocessorExpression.evaluate(expression, state.defines);
      if (value.isEmpty()) {
         state.undecidable++;
         return true;
      } else {
         return value.get();
      }
   }

   private String rewritten(String expression, IncludeExpander.State state) {
      PreprocessorExpression.Verdict verdict = PreprocessorExpression.decide(expression, state.defines);
      if (!verdict.fractional()) {
         return null;
      } else {
         return verdict.taken().orElse(true) ? "1" : "0";
      }
   }

   private void follow(Path from, String spec, int depth, IncludeExpander.State state) throws IOException {
      Optional<Path> target = spec.startsWith("/") ? this.source.resolveInsideShaders(spec) : this.source.resolveRelativeTo(from, spec);
      if (target.isEmpty()) {
         state.missing++;
         state.emit("#error include not found: " + spec, true);
      } else {
         state.followed++;
         this.expandFile(target.get(), depth + 1, state);
      }
   }

   private String track(String line, IncludeExpander.State state) {
      Matcher undef = UNDEF.matcher(line);
      if (undef.matches()) {
         state.defines.remove(undef.group(1));
         return line;
      } else {
         Matcher original = DEFINE.matcher(line);
         String rewritten = OptionRewriter.apply(line, this.settings.chosen(), this.settings.scale());
         Matcher applied = DEFINE.matcher(rewritten);
         if (applied.matches()) {
            state.defines.put(applied.group(1), LINE_COMMENT.matcher(applied.group(2)).replaceAll("").trim());
         } else if (original.matches()) {
            state.defines.remove(original.group(1));
         }

         return rewritten;
      }
   }

   public record ExpandedUnit(String entry, List<String> lines, String version, ExpansionStats stats, BitSet live, Map<String, String> defines) {
      public ExpandedUnit(String entry, List<String> lines, String version, ExpansionStats stats, BitSet live, Map<String, String> defines) {
         live = (BitSet)live.clone();
         defines = Map.copyOf(defines);
         this.entry = entry;
         this.lines = lines;
         this.version = version;
         this.stats = stats;
         this.live = live;
         this.defines = defines;
      }

      public BitSet live() {
         return (BitSet)this.live.clone();
      }

      public String text() {
         return String.join("\n", this.lines);
      }

      public boolean isLive(int line) {
         return this.live.get(line);
      }
   }

   private record Logical(String text, int number, List<String> physical) {
   }

   private record LogicalLinesOf(Path file) {
   }

   private static final class State {
      private final Map<String, String> defines;
      private final Set<String> loose;
      private final List<String> output = new ArrayList<>();
      private final BitSet live = new BitSet();
      private final Set<String> onPath = new HashSet<>();
      private final Set<String> everSeen = new HashSet<>();
      private String version;
      private long characters;
      private int filesExpanded;
      private int exhausted;
      private int seen;
      private int followed;
      private int skipped;
      private int missing;
      private int duplicates;
      private int cycles;
      private int maxDepth;
      private int tooDeep;
      private int conditionals;
      private int undecidable;
      private int openInOutput;
      private boolean inBlockComment;

      private State(Map<String, String> defines, Set<String> loose) {
         this.defines = new LinkedHashMap<>(defines);
         this.loose = loose;
      }

      private void loose(String relative, IncludeExpander.Logical logical, String decided) {
         this.loose.add(relative + ":" + logical.number() + " writes " + logical.text().trim() + ", and " + decided);
      }

      private void emit(String line, boolean taken) {
         this.add(line, taken);
         this.inBlockComment = BlockComments.openAfter(line, this.inBlockComment);
      }

      private void emit(List<String> lines, boolean taken) {
         StringBuilder joined = new StringBuilder();

         for (String line : lines) {
            this.add(line, taken);
            joined.append(line.endsWith("\\") ? line.substring(0, line.length() - 1) : line);
         }

         this.inBlockComment = BlockComments.openAfter(joined.toString(), this.inBlockComment);
      }

      private void add(String line, boolean taken) {
         this.live.set(this.output.size(), taken);
         this.output.add(line);
         this.characters = this.characters + (line.length() + 1);
      }

      private boolean overBudget() {
         return this.output.size() > 400000 || this.characters > 4000000L;
      }

      private void giveUp(String relative) {
         if (this.exhausted++ == 0) {
            this.emit("#error include budget exhausted at " + relative, true);
         }
      }

      private ExpansionStats toStats() {
         return new ExpansionStats(
            this.seen,
            this.followed,
            this.skipped,
            this.missing,
            this.duplicates,
            this.cycles,
            this.maxDepth,
            this.tooDeep,
            this.conditionals,
            this.undecidable,
            this.exhausted
         );
      }
   }
}
