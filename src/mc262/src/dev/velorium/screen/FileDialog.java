package dev.velorium.screen;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

// 26.2 form: LWJGL 3.4.1 has no SDL dialog API (that arrives with 3.4.3 on
// 26.3); the native dialog here is tinyfd, whose calls block until the user
// answers, so the question is asked on a worker thread and the future is
// completed there.
public final class FileDialog {
   private static final String FILTER = "*.txt";
   private static final String FILTER_LABEL = "Shader Pack Settings (.txt)";

   private FileDialog() {
   }

   public static CompletableFuture<Optional<Path>> choose(FileDialog.Kind kind, String title, Path origin) {
      CompletableFuture<Optional<Path>> answer = new CompletableFuture<>();
      Thread asker = new Thread(() -> {
         try {
            answer.complete(Optional.ofNullable(ask(kind, title, origin)));
         } catch (LinkageError | RuntimeException failure) {
            answer.completeExceptionally(failure);
         }
      }, "velorium-file-dialog");
      asker.setDaemon(true);
      asker.start();
      return answer;
   }

   private static Path ask(FileDialog.Kind kind, String title, Path origin) {
      String at = origin.toAbsolutePath().toString();
      String chosen;
      try (MemoryStack stack = MemoryStack.stackPush()) {
         PointerBuffer filters = stack.mallocPointer(1);
         filters.put(stack.UTF8(FILTER));
         filters.flip();
         chosen = kind == FileDialog.Kind.SAVE
            ? TinyFileDialogs.tinyfd_saveFileDialog(title, at, filters, FILTER_LABEL)
            : TinyFileDialogs.tinyfd_openFileDialog(title, at, filters, FILTER_LABEL, false);
      }

      return chosen == null || chosen.isEmpty() ? null : Paths.get(chosen);
   }

   public static enum Kind {
      OPEN,
      SAVE;
   }
}
