package dev.velorium.glsl;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class LocalZeroes {
   public static final String VERSION = "locals-2";
   private static final int MAGIC = 119734787;
   private static final int HEADER_WORDS = 5;
   private static final int OP_UNDEF = 1;
   private static final int OP_ENTRY_POINT = 15;
   private static final int OP_TYPE_FIRST = 19;
   private static final int OP_TYPE_LAST = 39;
   private static final int OP_TYPE_IMAGE = 25;
   private static final int OP_TYPE_SAMPLER = 26;
   private static final int OP_TYPE_SAMPLED_IMAGE = 27;
   private static final int OP_TYPE_ARRAY = 28;
   private static final int OP_TYPE_RUNTIME_ARRAY = 29;
   private static final int OP_TYPE_STRUCT = 30;
   private static final int OP_TYPE_OPAQUE = 31;
   private static final int OP_TYPE_POINTER = 32;
   private static final int OP_TYPE_FORWARD_POINTER = 39;
   private static final int OP_CONSTANT_NULL = 46;
   private static final int OP_FUNCTION = 54;
   private static final int OP_FUNCTION_PARAMETER = 55;
   private static final int OP_FUNCTION_END = 56;
   private static final int OP_FUNCTION_CALL = 57;
   private static final int OP_VARIABLE = 59;
   private static final int OP_LOAD = 61;
   private static final int OP_STORE = 62;
   private static final int OP_COPY_MEMORY = 63;
   private static final int OP_ACCESS_CHAIN = 65;
   private static final int OP_IN_BOUNDS_ACCESS_CHAIN = 66;
   private static final int OP_PTR_ACCESS_CHAIN = 67;
   private static final int OP_COPY_OBJECT = 83;
   private static final int OP_LABEL = 248;
   private static final int OP_BRANCH = 249;
   private static final int OP_BRANCH_CONDITIONAL = 250;
   private static final int OP_SWITCH = 251;
   private static final int OP_KILL = 252;
   private static final int OP_RETURN = 253;
   private static final int OP_RETURN_VALUE = 254;
   private static final int OP_UNREACHABLE = 255;
   private static final int OP_TERMINATE_INVOCATION = 4416;
   private static final int STORAGE_PRIVATE = 6;
   private static final int STORAGE_FUNCTION = 7;
   private static final int CONSTANT_NULL_HEAD = 196654;
   private static final int VARIABLE_WITH_INITIALISER_HEAD = 327739;
   private static final int MOST_ROUNDS = 32;

   private LocalZeroes() {
   }

   public static LocalZeroes.Result apply(int[] words) {
      if (!readable(words)) {
         return new LocalZeroes.Result(words, 0, 0);
      } else {
         LocalZeroes.Types types = LocalZeroes.Types.read(words);
         List<Integer> entryPoints = new ArrayList<>();
         List<Integer> privateIds = new ArrayList<>();
         List<Integer> privateAt = new ArrayList<>();
         Map<Integer, Integer> undefAt = new LinkedHashMap<>();
         int at = 5;

         while (at < words.length) {
            int count = words[at] >>> 16;
            int opcode = words[at] & 65535;
            if (opcode == 15 && count >= 3) {
               entryPoints.add(words[at + 2]);
            } else if (opcode == 59 && count == 4 && words[at + 3] == 6 && types.zeroablePointee(words[at + 1]) != null) {
               privateIds.add(words[at + 2]);
               privateAt.add(at);
            } else if (opcode == 1 && count == 3 && types.zeroable(words[at + 1])) {
               undefAt.put(at, words[at + 1]);
            }

            at += count;
         }

         List<LocalZeroes.Function> functions = new ArrayList<>();
         at = 5;

         while (at < words.length) {
            int count = words[at] >>> 16;
            if ((words[at] & 65535) == 54) {
               LocalZeroes.Function function = LocalZeroes.Function.read(words, at, types, privateIds);
               functions.add(function);
               at = function.end();
            } else {
               at += count;
            }
         }

         Map<Integer, Integer> zeroAt = new LinkedHashMap<>();
         readFirst(words, functions, entryPoints, privateAt, types, zeroAt);
         if (zeroAt.isEmpty() && undefAt.isEmpty()) {
            return new LocalZeroes.Result(words, 0, 0);
         } else {
            Map<Integer, Integer> nulls = new LinkedHashMap<>();
            Map<Integer, List<Integer>> undefsByType = new LinkedHashMap<>();
            int bound = words[3];

            for (int pointee : zeroAt.values()) {
               if (!nulls.containsKey(pointee)) {
                  nulls.put(pointee, bound++);
               }
            }

            for (Entry<Integer, Integer> undef : undefAt.entrySet()) {
               undefsByType.computeIfAbsent(undef.getValue(), var0x -> new ArrayList<>()).add(words[undef.getKey() + 2]);
            }

            int[] out = new int[words.length + 3 * nulls.size() + zeroAt.size()];
            System.arraycopy(words, 0, out, 0, 5);
            out[3] = bound;
            int to = 5;
            at = 5;

            while (at < words.length) {
               int count = words[at] >>> 16;
               int opcode = words[at] & 65535;
               Integer pointeex = zeroAt.get(at);
               if (pointeex != null) {
                  out[to] = 327739;
                  out[to + 1] = words[at + 1];
                  out[to + 2] = words[at + 2];
                  out[to + 3] = words[at + 3];
                  out[to + 4] = nulls.get(pointeex);
                  to += 5;
                  at += count;
               } else if (undefAt.containsKey(at)) {
                  at += count;
               } else {
                  System.arraycopy(words, at, out, to, count);
                  to += count;
                  at += count;
                  if (opcode >= 19 && opcode <= 39 && opcode != 39 && count >= 2) {
                     int type = words[at - count + 1];
                     Integer zero = nulls.get(type);
                     if (zero != null) {
                        out[to] = 196654;
                        out[to + 1] = type;
                        out[to + 2] = zero;
                        to += 3;
                     }

                     for (int id : undefsByType.getOrDefault(type, List.of())) {
                        out[to] = 196654;
                        out[to + 1] = type;
                        out[to + 2] = id;
                        to += 3;
                     }
                  }
               }
            }

            return new LocalZeroes.Result(out, zeroAt.size(), undefAt.size());
         }
      }
   }

   static boolean readable(int[] words) {
      return words.length >= 5 && words[0] == 119734787 && wellFormed(words);
   }

   private static boolean wellFormed(int[] words) {
      int at = 5;

      while (at < words.length) {
         int count = words[at] >>> 16;
         if (count == 0 || at + count > words.length) {
            return false;
         }

         at += count;
      }

      return true;
   }

   private static void readFirst(
      int[] words,
      List<LocalZeroes.Function> functions,
      List<Integer> entryPoints,
      List<Integer> privateAt,
      LocalZeroes.Types types,
      Map<Integer, Integer> zeroAt
   ) {
      Map<Integer, LocalZeroes.Function> byId = new HashMap<>();
      Map<Integer, LocalZeroes.Summary> summaries = new HashMap<>();

      for (LocalZeroes.Function function : functions) {
         byId.put(function.id(), function);
         summaries.put(function.id(), LocalZeroes.Summary.unknown(function.shared()));
      }

      Map<Integer, BitSet> needs = new HashMap<>();

      for (int round = 0; round < 32; round++) {
         boolean moved = false;

         for (LocalZeroes.Function function : functions) {
            BitSet read = new BitSet(function.tracked());
            LocalZeroes.Summary summary = walk(words, function, byId, summaries, read);
            needs.put(function.id(), read);
            if (!summary.equals(summaries.get(function.id()))) {
               summaries.put(function.id(), summary);
               moved = true;
            }
         }

         if (!moved) {
            break;
         }
      }

      for (LocalZeroes.Function functionx : functions) {
         BitSet read = needs.get(functionx.id());
         boolean root = entryPoints.contains(functionx.id());

         for (int index = read.nextSetBit(0); index >= 0; index = read.nextSetBit(index + 1)) {
            int position;
            if (index >= functionx.shared()) {
               position = functionx.localAt().get(index - functionx.shared());
            } else {
               if (!root || index < functionx.parameters()) {
                  continue;
               }

               position = privateAt.get(index - functionx.parameters());
            }

            zeroAt.put(position, types.zeroablePointee(words[position + 1]));
         }
      }
   }

   private static LocalZeroes.Summary walk(
      int[] words, LocalZeroes.Function function, Map<Integer, LocalZeroes.Function> byId, Map<Integer, LocalZeroes.Summary> summaries, BitSet read
   ) {
      int tracked = function.tracked();
      List<LocalZeroes.Block> blocks = function.blocks();
      if (blocks.isEmpty()) {
         return LocalZeroes.Summary.unknown(function.shared());
      } else {
         List<List<Integer>> predecessors = new ArrayList<>();

         for (int index = 0; index < blocks.size(); index++) {
            predecessors.add(new ArrayList<>());
         }

         for (int index = 0; index < blocks.size(); index++) {
            for (int label : blocks.get(index).successors()) {
               Integer target = function.labelToBlock().get(label);
               if (target != null) {
                  predecessors.get(target).add(index);
               }
            }
         }

         BitSet[] in = new BitSet[blocks.size()];
         BitSet[] out = new BitSet[blocks.size()];

         for (int index = 0; index < blocks.size(); index++) {
            in[index] = new BitSet(tracked);
            if (index > 0) {
               in[index].set(0, tracked);
            }

            out[index] = transfer(words, function, blocks.get(index), in[index], byId, summaries, null);
         }

         boolean moved = true;

         while (moved) {
            moved = false;

            for (int index = 1; index < blocks.size(); index++) {
               List<Integer> preds = predecessors.get(index);
               if (!preds.isEmpty()) {
                  BitSet meet = new BitSet(tracked);
                  meet.set(0, tracked);

                  for (int pred : preds) {
                     meet.and(out[pred]);
                  }

                  if (!meet.equals(in[index])) {
                     in[index] = meet;
                     out[index] = transfer(words, function, blocks.get(index), meet, byId, summaries, null);
                     moved = true;
                  }
               }
            }
         }

         BitSet defined = new BitSet(tracked);
         defined.set(0, tracked);

         for (int indexx = 0; indexx < blocks.size(); indexx++) {
            transfer(words, function, blocks.get(indexx), in[indexx], byId, summaries, read);
            if (blocks.get(indexx).returns()) {
               defined.and(out[indexx]);
            }
         }

         return new LocalZeroes.Summary(read.get(0, function.shared()), defined.get(0, function.shared()));
      }
   }

   private static BitSet transfer(
      int[] words,
      LocalZeroes.Function function,
      LocalZeroes.Block block,
      BitSet in,
      Map<Integer, LocalZeroes.Function> byId,
      Map<Integer, LocalZeroes.Summary> summaries,
      BitSet read
   ) {
      BitSet defined = (BitSet)in.clone();
      Map<Integer, Integer> index = function.index();
      Map<Integer, Integer> aliases = function.aliases();
      int at = block.start();

      while (at < block.end()) {
         int count = words[at] >>> 16;
         int opcode = words[at] & 65535;
         switch (opcode) {
            case 57:
               call(words, at, function, byId, summaries, defined, read);
            case 58:
            case 59:
            case 60:
            default:
               break;
            case 61:
               use(words[at + 3], defined, index, aliases, read);
               break;
            case 62:
               define(words[at + 1], defined, index);
               break;
            case 63:
               use(words[at + 2], defined, index, aliases, read);
               define(words[at + 1], defined, index);
         }

         at += count;
      }

      return defined;
   }

   private static void call(
      int[] words,
      int at,
      LocalZeroes.Function caller,
      Map<Integer, LocalZeroes.Function> byId,
      Map<Integer, LocalZeroes.Summary> summaries,
      BitSet defined,
      BitSet read
   ) {
      int count = words[at] >>> 16;
      LocalZeroes.Function callee = byId.get(words[at + 3]);
      LocalZeroes.Summary summary = summaries.get(words[at + 3]);
      Map<Integer, Integer> index = caller.index();
      Map<Integer, Integer> aliases = caller.aliases();

      for (int argument = 0; argument + 4 < count; argument++) {
         int pointer = words[at + 4 + argument];
         if (summary == null || summary.readsFirst().get(argument)) {
            use(pointer, defined, index, aliases, read);
         }

         if (summary != null && summary.defines().get(argument)) {
            define(pointer, defined, index);
         }
      }

      if (callee != null && summary != null) {
         int globals = caller.shared() - caller.parameters();

         for (int k = 0; k < globals; k++) {
            int here = caller.parameters() + k;
            int there = callee.parameters() + k;
            if (summary.readsFirst().get(there) && !defined.get(here) && read != null) {
               read.set(here);
            }

            if (summary.defines().get(there)) {
               defined.set(here);
            }
         }
      } else {
         for (int k = caller.parameters(); k < caller.shared(); k++) {
            if (!defined.get(k) && read != null) {
               read.set(k);
            }
         }
      }
   }

   private static void define(int pointer, BitSet defined, Map<Integer, Integer> index) {
      Integer whole = index.get(pointer);
      if (whole != null) {
         defined.set(whole);
      }
   }

   private static void use(int pointer, BitSet defined, Map<Integer, Integer> index, Map<Integer, Integer> aliases, BitSet read) {
      Integer base = base(pointer, index, aliases);
      if (base != null && !defined.get(base) && read != null) {
         read.set(base);
      }
   }

   private static Integer base(int pointer, Map<Integer, Integer> index, Map<Integer, Integer> aliases) {
      Integer direct = index.get(pointer);
      return direct != null ? direct : aliases.get(pointer);
   }

   private static boolean terminator(int opcode) {
      return opcode == 249 || opcode == 250 || opcode == 251 || opcode == 252 || opcode == 253 || opcode == 254 || opcode == 255 || opcode == 4416;
   }

   private static List<Integer> successors(int[] words, int at) {
      int count = words[at] >>> 16;
      int opcode = words[at] & 65535;
      List<Integer> targets = new ArrayList<>();
      if (opcode == 249) {
         targets.add(words[at + 1]);
      } else if (opcode == 250) {
         targets.add(words[at + 2]);
         targets.add(words[at + 3]);
      } else if (opcode == 251) {
         targets.add(words[at + 2]);

         for (int label = at + 4; label < at + count; label += 2) {
            targets.add(words[label]);
         }
      }

      return targets;
   }

   private record Block(int start, int end, List<Integer> successors, boolean returns) {
   }

   private record Function(
      int id,
      int end,
      int parameters,
      int shared,
      List<LocalZeroes.Block> blocks,
      Map<Integer, Integer> labelToBlock,
      Map<Integer, Integer> index,
      List<Integer> localAt,
      Map<Integer, Integer> aliases
   ) {
      static LocalZeroes.Function read(int[] words, int start, LocalZeroes.Types types, List<Integer> privateIds) {
         int id = words[start + 2];
         List<LocalZeroes.Block> blocks = new ArrayList<>();
         Map<Integer, Integer> labelToBlock = new HashMap<>();
         Map<Integer, Integer> index = new LinkedHashMap<>();
         List<Integer> localAt = new ArrayList<>();
         Map<Integer, Integer> aliases = new HashMap<>();
         int parameters = 0;

         int at;
         for (at = start + (words[start] >>> 16); at < words.length && (words[at] & 65535) == 55; at += words[at] >>> 16) {
            if (types.zeroablePointee(words[at + 1]) != null) {
               index.put(words[at + 2], parameters);
            }

            parameters++;
         }

         for (int k = 0; k < privateIds.size(); k++) {
            index.put(privateIds.get(k), parameters + k);
         }

         int shared = parameters + privateIds.size();
         int blockStart = -1;

         while (at < words.length) {
            int count = words[at] >>> 16;
            int opcode = words[at] & 65535;
            if (opcode == 56) {
               at += count;
               break;
            }

            if (opcode == 248) {
               blockStart = at;
               labelToBlock.put(words[at + 1], blocks.size());
            } else if (opcode == 59 && count == 4 && words[at + 3] == 7) {
               if (types.zeroablePointee(words[at + 1]) != null) {
                  index.put(words[at + 2], shared + localAt.size());
                  localAt.add(at);
               }
            } else if (opcode == 65 || opcode == 66 || opcode == 67 || opcode == 83) {
               Integer base = LocalZeroes.base(words[at + 3], index, aliases);
               if (base != null) {
                  aliases.put(words[at + 2], base);
               }
            } else if (LocalZeroes.terminator(opcode)) {
               blocks.add(new LocalZeroes.Block(blockStart, at + count, LocalZeroes.successors(words, at), opcode == 253 || opcode == 254));
               blockStart = -1;
            }

            at += count;
         }

         return new LocalZeroes.Function(id, at, parameters, shared, blocks, labelToBlock, index, localAt, aliases);
      }

      int tracked() {
         return this.shared + this.localAt.size();
      }
   }

   public record Result(int[] words, int variables, int undefs) {
      public boolean changed() {
         return this.variables > 0 || this.undefs > 0;
      }
   }

   private record Summary(BitSet readsFirst, BitSet defines) {
      static LocalZeroes.Summary unknown(int shared) {
         BitSet reads = new BitSet(shared);
         reads.set(0, shared);
         return new LocalZeroes.Summary(reads, new BitSet(shared));
      }
   }

   private record Types(Map<Integer, Integer> opcodes, Map<Integer, int[]> members, Map<Integer, Integer> pointees) {
      static LocalZeroes.Types read(int[] words) {
         Map<Integer, Integer> opcodes = new HashMap<>();
         Map<Integer, int[]> members = new HashMap<>();
         Map<Integer, Integer> pointees = new HashMap<>();
         int at = 5;

         while (at < words.length) {
            int count = words[at] >>> 16;
            int opcode = words[at] & 65535;
            if (opcode >= 19 && opcode <= 39 && opcode != 39 && count >= 2) {
               int id = words[at + 1];
               opcodes.put(id, opcode);
               if (opcode == 32 && count >= 4) {
                  pointees.put(id, words[at + 3]);
               } else if (opcode == 28 && count >= 3) {
                  members.put(id, new int[]{words[at + 2]});
               } else if (opcode == 30) {
                  int[] made = new int[count - 2];
                  System.arraycopy(words, at + 2, made, 0, made.length);
                  members.put(id, made);
               }
            }

            at += count;
         }

         return new LocalZeroes.Types(opcodes, members, pointees);
      }

      Integer zeroablePointee(int pointerType) {
         Integer pointee = this.pointees.get(pointerType);
         return pointee != null && this.zeroable(pointee) ? pointee : null;
      }

      boolean zeroable(int type) {
         Integer opcode = this.opcodes.get(type);
         if (opcode != null && opcode != 25 && opcode != 26 && opcode != 27 && opcode != 29 && opcode != 31 && opcode != 32) {
            for (int member : this.members.getOrDefault(type, new int[0])) {
               if (!this.zeroable(member)) {
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      }
   }
}
