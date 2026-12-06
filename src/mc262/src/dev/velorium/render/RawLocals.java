package dev.velorium.render;

import dev.velorium.Velorium;
import dev.velorium.glsl.LocalZeroes;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import org.lwjgl.system.MemoryUtil;

public final class RawLocals {
   private static final boolean PROPERTY = Boolean.getBoolean("velorium.rawLocals");
   private static final String ARM_FILE = "raw-locals";
   private static volatile boolean armed;
   private static final ThreadLocal<Boolean> SNAPSHOT = new ThreadLocal<>();
   private static final AtomicLong WALKED = new AtomicLong();
   private static final AtomicLong ZEROED = new AtomicLong();
   private static final AtomicLong VALUES = new AtomicLong();

   private RawLocals() {
   }

   public static void read(Path gameDirectory) {
      armed = PROPERTY || Files.isRegularFile(gameDirectory.resolve("velorium").resolve("raw-locals"));
   }

   public static void begin() {
      SNAPSHOT.set(armed);
   }

   public static void end() {
      SNAPSHOT.remove();
   }

   private static boolean raw() {
      Boolean snapshot = SNAPSHOT.get();
      return snapshot != null ? snapshot : armed;
   }

   public static String cacheWord() {
      return raw() ? "raw-locals" : "zeroed-locals";
   }

   public static ByteBuffer patch(String filename, ByteBuffer spirv) {
      if (!raw() && ours(filename)) {
         WALKED.incrementAndGet();
         int[] words = new int[spirv.remaining() / 4];
         spirv.duplicate().order(ByteOrder.nativeOrder()).asIntBuffer().get(words);
         LocalZeroes.Result result = LocalZeroes.apply(words);
         if (!result.changed()) {
            return spirv;
         } else {
            ByteBuffer zeroed = MemoryUtil.memCalloc(result.words().length * 4);
            zeroed.order(ByteOrder.nativeOrder()).asIntBuffer().put(result.words());
            MemoryUtil.memFree(spirv);
            ZEROED.incrementAndGet();
            VALUES.addAndGet(result.variables() + result.undefs());
            return zeroed;
         }
      } else {
         return spirv;
      }
   }

   public static boolean ours(String filename) {
      return filename.startsWith("velorium_") || filename.startsWith("pack/");
   }

   public static void say(long compiled) {
      long walked = WALKED.getAndSet(0L);
      long zeroed = ZEROED.getAndSet(0L);
      long values = VALUES.getAndSet(0L);
      if (armed) {
         Velorium.logger()
            .warn(
               "Uninitialised variables left RAW, asked for by velorium/{} or by -Dvelorium.rawLocals ({} modules built this load, none walked): a pack reading one before writing it gets whatever the register held here and zero under Iris; remove the file to go back",
               "raw-locals",
               compiled
            );
      } else {
         Velorium.logger()
            .info(
               "Uninitialised variables given their zero: {} values in {} of the {} pack modules walked ({} modules built this load in all, the rest served already zeroed), which is the default. velorium/{} would leave them raw, and this line is said either way so that a reading can name the state it was taken under",
               new Object[]{values, zeroed, walked, compiled, "raw-locals"}
            );
      }
   }
}
