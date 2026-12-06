package dev.velorium.glsl;

import java.util.BitSet;

public final class DebugNames {
   public static final String VERSION = "names-1";
   private static final int HEADER_WORDS = 5;
   private static final int OP_NAME = 5;
   private static final int OP_MEMBER_NAME = 6;
   private static final int OP_TYPE_ARRAY = 28;
   private static final int OP_TYPE_RUNTIME_ARRAY = 29;
   private static final int OP_TYPE_POINTER = 32;
   private static final int OP_VARIABLE = 59;
   private static final int[] KEPT_CLASSES = new int[]{0, 1, 2, 3, 9, 11, 12};

   private DebugNames() {
   }

   public static DebugNames.Result strip(int[] words) {
      if (!LocalZeroes.readable(words)) {
         return new DebugNames.Result(words, 0);
      } else {
         BitSet kept = keptIds(words);
         int dropped = 0;
         int keptWords = 5;
         int at = 5;

         while (at < words.length) {
            int length = words[at] >>> 16;
            if (drops(words, at, kept)) {
               dropped++;
            } else {
               keptWords += length;
            }

            at += length;
         }

         if (dropped == 0) {
            return new DebugNames.Result(words, 0);
         } else {
            int[] out = new int[keptWords];
            System.arraycopy(words, 0, out, 0, 5);
            int write = 5;
            int atx = 5;

            while (atx < words.length) {
               int length = words[atx] >>> 16;
               if (!drops(words, atx, kept)) {
                  System.arraycopy(words, atx, out, write, length);
                  write += length;
               }

               atx += length;
            }

            return new DebugNames.Result(out, dropped);
         }
      }
   }

   private static boolean drops(int[] words, int at, BitSet kept) {
      int opcode = words[at] & 65535;
      int length = words[at] >>> 16;
      if (length >= 3 && (opcode == 5 || opcode == 6)) {
         int target = words[at + 1];
         return target >= 0 && !kept.get(target);
      } else {
         return false;
      }
   }

   private static BitSet keptIds(int[] words) {
      BitSet kept = new BitSet();
      int[] pointee = new int[Math.min(Math.max(words[3], 1), words.length)];
      int[] element = new int[pointee.length];
      int at = 5;

      while (at < words.length) {
         int length = words[at] >>> 16;
         int opcode = words[at] & 65535;
         switch (opcode) {
            case 28:
            case 29:
               if (length >= 3 && inRange(words[at + 1], element)) {
                  element[words[at + 1]] = words[at + 2];
               }
               break;
            case 32:
               if (length >= 4 && inRange(words[at + 1], pointee)) {
                  pointee[words[at + 1]] = words[at + 3];
               }
               break;
            case 59:
               if (length >= 4 && isKept(words[at + 3])) {
                  int id = words[at + 2];
                  if (id >= 0) {
                     kept.set(id);
                  }

                  int type = inRange(words[at + 1], pointee) ? pointee[words[at + 1]] : 0;

                  for (int step = 0; step < 8 && type > 0; step++) {
                     kept.set(type);
                     int inner = inRange(type, element) ? element[type] : 0;
                     if (inner <= 0) {
                        break;
                     }

                     type = inner;
                  }
               }
         }

         at += length;
      }

      return kept;
   }

   private static boolean inRange(int id, int[] table) {
      return id > 0 && id < table.length;
   }

   private static boolean isKept(int storageClass) {
      for (int kept : KEPT_CLASSES) {
         if (kept == storageClass) {
            return true;
         }
      }

      return false;
   }

   public record Result(int[] words, int dropped) {
      public boolean changed() {
         return this.dropped > 0;
      }
   }
}
