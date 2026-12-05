package dev.velorium.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.sdl.SDL_DialogFileFilter.Buffer;
import org.lwjgl.system.MemoryUtil;

public final class FileDialog {
   private static final String FILTER = "txt";
   private static final String FILTER_LABEL = "Shader Pack Settings (.txt)";
   private static final Map<Long, CompletableFuture<Optional<Path>>> WAITING = new ConcurrentHashMap<>();
   private static final AtomicLong NEXT = new AtomicLong(1L);

   private FileDialog() {
   }

   public static CompletableFuture<Optional<Path>> choose(FileDialog.Kind kind, String title, Path origin) {
      CompletableFuture<Optional<Path>> answer = new CompletableFuture<>();
      long question = NEXT.getAndIncrement();
      WAITING.put(question, answer);

      try {
         ask(kind, title, origin, question);
      } catch (LinkageError | RuntimeException var7) {
         WAITING.remove(question);
         answer.completeExceptionally(var7);
      }

      return answer;
   }

   private static void ask(FileDialog.Kind kind, String title, Path origin, long question) {
      RenderSystem.assertOnRenderThread();
      Buffer filters = FileDialog.Kept.FILTERS;
      long window = Minecraft.getInstance().getWindow().handle();
      int properties = SDLProperties.SDL_CreateProperties();
      if (properties == 0) {
         throw new IllegalStateException("SDL could not make a file dialog: " + SDLError.SDL_GetError());
      } else {
         try {
            SDLProperties.SDL_SetPointerProperty(properties, "SDL.filedialog.window", window);
            SDLProperties.SDL_SetPointerProperty(properties, "SDL.filedialog.filters", filters.address());
            SDLProperties.SDL_SetNumberProperty(properties, "SDL.filedialog.nfilters", filters.remaining());
            SDLProperties.SDL_SetStringProperty(properties, "SDL.filedialog.title", title);
            String at = origin.toAbsolutePath().toString();
            SDLProperties.SDL_SetStringProperty(properties, "SDL.filedialog.location", at);
            int type = kind == FileDialog.Kind.SAVE ? 1 : 0;
            SDLDialog.SDL_ShowFileDialogWithProperties(type, FileDialog.Kept.CALLBACK, question, properties);
         } finally {
            SDLProperties.SDL_DestroyProperties(properties);
         }
      }
   }

   private static void answered(long question, long files, int filter) {
      CompletableFuture<Optional<Path>> answer = WAITING.remove(question);
      if (answer != null) {
         try {
            if (files == 0L) {
               answer.completeExceptionally(new IllegalStateException("SDL could not show a file dialog: " + SDLError.SDL_GetError()));
               return;
            }

            long first = MemoryUtil.memGetAddress(files);
            answer.complete(first == 0L ? Optional.empty() : Optional.of(Paths.get(MemoryUtil.memUTF8(first))));
         } catch (RuntimeException var8) {
            answer.completeExceptionally(var8);
         }
      }
   }

   private static final class Kept {
      static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create(FileDialog::answered);
      private static final ByteBuffer LABEL = MemoryUtil.memUTF8("Shader Pack Settings (.txt)");
      private static final ByteBuffer PATTERN = MemoryUtil.memUTF8("txt");
      static final Buffer FILTERS = SDL_DialogFileFilter.calloc(1);

      static {
         ((SDL_DialogFileFilter)FILTERS.get(0)).set(LABEL, PATTERN);
      }
   }

   public static enum Kind {
      OPEN,
      SAVE;
   }
}
