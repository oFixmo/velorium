package dev.velorium.render;

import com.mojang.blaze3d.vulkan.VulkanDevice;
import dev.velorium.cache.ModuleCache;
import dev.velorium.glsl.LoadClock;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.spvc.Spvc;
import org.lwjgl.util.spvc.SpvcReflectedResource;
import org.lwjgl.util.spvc.SpvcReflectedResource.Buffer;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

// 26.2 form: there is no SpvModule reflection type here — the intermediary
// module reflects uniform buffers and sampled images only — so the binding
// walk (buffers first, then images, separate image/sampler refused) reads
// the SPIR-V through SPIRV-Cross itself, in the same type order the 26.3
// reflection walk used.
public final class ComputeShader {
   private ComputeShader() {
   }

   public static ComputeShader.@Nullable Compiled build(VulkanDevice vulkan, String label, String source, String stage, Function<String, ByteBuffer> compile) throws Exception {
      long began = System.nanoTime();
      RawLocals.begin();

      ComputeShader.Compiled var9;
      try {
         ByteBuffer spirv = compile.apply(source);
         ModuleCache.building(label);
         if (spirv == null) {
            return null;
         }

         ByteBuffer patched = RawLocals.patch(label, spirv);
         List<ComputeShader.Binding> bindings = bindings(patched);
         MemoryStack stack = MemoryStack.stackPush();

         try {
            VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(patched);
            LongBuffer handle = stack.callocLong(1);
            int result = VK12.vkCreateShaderModule(vulkan.vkDevice(), info, null, handle);
            if (result != 0) {
               throw new IllegalStateException("vkCreateShaderModule answered " + result);
            }

            var9 = new ComputeShader.Compiled(handle.get(0), List.copyOf(bindings));
         } catch (Throwable var13) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var12) {
                  var13.addSuppressed(var12);
               }
            }

            throw var13;
         }

         if (stack != null) {
            stack.close();
         }
      } finally {
         RawLocals.end();
         LoadClock.module(System.nanoTime() - began);
      }

      return var9;
   }

   private static List<ComputeShader.Binding> bindings(ByteBuffer spirv) {
      List<ComputeShader.Binding> bindings = new ArrayList<>();
      try (MemoryStack stack = MemoryStack.stackPush()) {
         PointerBuffer pointer = stack.callocPointer(1);
         if (Spvc.spvc_context_create(pointer) != 0) {
            throw new IllegalStateException("SPIRV-Cross could not make a context for a compute module");
         }

         long context = pointer.get(0);

         try {
            if (Spvc.spvc_context_parse_spirv(context, spirv.asIntBuffer(), spirv.remaining() / 4, pointer) != 0) {
               throw new IllegalStateException("SPIRV-Cross could not parse a compute module");
            }

            long ir = pointer.get(0);
            if (Spvc.spvc_context_create_compiler(context, 0, ir, 1, pointer) != 0) {
               throw new IllegalStateException("SPIRV-Cross could not make a compiler for a compute module");
            }

            long compiler = pointer.get(0);
            if (Spvc.spvc_compiler_create_shader_resources(compiler, pointer) != 0) {
               throw new IllegalStateException("SPIRV-Cross could not reflect a compute module");
            }

            long resources = pointer.get(0);

            for (int type : new int[]{1, 2, 6, 7}) {
               boolean buffer = type == 1 || type == 2;

               for (String name : names(stack, resources, type)) {
                  bindings.add(new ComputeShader.Binding(buffer, name));
               }
            }

            for (int type : new int[]{10, 11}) {
               List<String> refused = names(stack, resources, type);
               if (!refused.isEmpty()) {
                  throw new IllegalStateException("a separate image or sampler, which the engine binds on no road, is declared by " + refused.getFirst());
               }
            }

            return bindings;
         } finally {
            Spvc.spvc_context_destroy(context);
         }
      }
   }

   private static List<String> names(MemoryStack stack, long resources, int type) {
      PointerBuffer list = stack.callocPointer(1);
      PointerBuffer count = stack.callocPointer(1);
      if (Spvc.spvc_resources_get_resource_list_for_type(resources, type, list, count) != 0) {
         return List.of();
      } else {
         int found = (int)count.get(0);
         if (found == 0) {
            return List.of();
         } else {
            List<String> names = new ArrayList<>(found);
            Buffer reflected = SpvcReflectedResource.create(list.get(0), found);

            for (int index = 0; index < found; index++) {
               names.add(((SpvcReflectedResource)reflected.get(index)).nameString());
            }

            return names;
         }
      }
   }

   public record Binding(boolean buffer, String name) {
   }

   public record Compiled(long module, List<ComputeShader.Binding> entries) {
   }
}
