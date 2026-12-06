package dev.velorium.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.vulkan.glsl.IntermediaryShaderModule;
import com.mojang.blaze3d.vulkan.glsl.ShaderCompileException;
import com.mojang.blaze3d.vulkan.VulkanDevice;
import com.mojang.blaze3d.vulkan.VulkanUtils;
import dev.velorium.Velorium;
import dev.velorium.glsl.GeometryFold;
import dev.velorium.glsl.PackProgram;
import dev.velorium.glsl.TranslatedUnit;
import dev.velorium.pack.model.ProgramStage;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.ShaderDefines;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

public final class GeometryStage {
   public static final int STAGE_BIT = 8;
   private static final Map<RenderPipeline, String> SHIPPED = Collections.synchronizedMap(new WeakHashMap<>());
   private static final Map<String, String> SHIPPED_BY_NAME = new ConcurrentHashMap<>();
   private static volatile boolean noted;
   private static volatile boolean served;
   private static final Map<String, GeometryStage.InFlight> PENDING = new ConcurrentHashMap<>();
   private static final ThreadLocal<GeometryStage.InFlight> BUILDING = new ThreadLocal<>();

   private GeometryStage() {
   }

   public static void serve(boolean answer) {
      served = answer;
   }

   public static boolean note(RenderPipeline pipeline, String path, PackProgram.Loaded loaded) {
      TranslatedUnit unit = loaded.program().stages().get(ProgramStage.GEOMETRY);
      if (unit == null) {
         return true;
      } else if (!served) {
         Velorium.logger()
            .error(
               "{} ships a geometry stage and this device has no geometryShader feature, so the program is set aside rather than drawn without the stage", path
            );
         return false;
      } else {
         file(pipeline, unit);
         return true;
      }
   }

   @Nullable
   public static String fragment(RenderPipeline pipeline, String path, PackProgram.Loaded loaded) {
      String fragment = loaded.program().stages().get(ProgramStage.FRAGMENT).text();
      TranslatedUnit unit = loaded.program().stages().get(ProgramStage.GEOMETRY);
      if (unit == null) {
         return fragment;
      } else if (served) {
         file(pipeline, unit);
         return fragment;
      } else {
         GeometryFold.Result fold = fold(pipeline, path, unit.text(), fragment);
         if (!fold.folded()) {
            Velorium.logger()
               .error(
                  "{} ships a geometry stage and this device has no geometryShader feature, and the stage {}, so the program is set aside rather than drawn without it",
                  path,
                  fold.refusal()
               );
            return null;
         } else {
            Velorium.logger()
               .info(
                  "{} ships a geometry stage and this device has no geometryShader feature; the stage only hands each corner on, so it is folded into the fragment stage",
                  path
               );
            return fold.fragment();
         }
      }
   }

   private static void file(RenderPipeline pipeline, TranslatedUnit unit) {
      SHIPPED.put(pipeline, unit.text());
      SHIPPED_BY_NAME.put(pipeline.getLocation().toString(), unit.text());
      noted = true;
   }

   public static void noteBeside(RenderPipeline variant, RenderPipeline base) {
      String text = SHIPPED.get(base);
      if (text == null) {
         text = SHIPPED_BY_NAME.get(base.getLocation().toString());
      }

      if (text != null) {
         SHIPPED.put(variant, text);
         SHIPPED_BY_NAME.put(variant.getLocation().toString(), text);
      }
   }

   public static boolean has(RenderPipeline pipeline) {
      return SHIPPED.containsKey(pipeline) || SHIPPED_BY_NAME.containsKey(pipeline.getLocation().toString());
   }

   public static boolean noted() {
      return noted;
   }

   public static boolean buildingHere() {
      return BUILDING.get() != null;
   }

   public static boolean hasPending(String pipelineName) {
      return PENDING.containsKey(pipelineName);
   }

   @Nullable
   public static IntermediaryShaderModule current(RenderPipeline pipeline) {
      if (pipeline != null) {
         GeometryStage.InFlight flight = PENDING.get(pipeline.getLocation().toString());
         if (flight != null && flight.module != null) {
            return flight.module;
         }
      }

      GeometryStage.InFlight flight = BUILDING.get();
      return flight != null ? flight.module : null;
   }

   @Nullable
   public static IntermediaryShaderModule current(String pipelineName) {
      GeometryStage.InFlight flight = PENDING.get(pipelineName);
      if (flight != null && flight.module != null) {
         return flight.module;
      } else {
         flight = BUILDING.get();
         return flight != null ? flight.module : null;
      }
   }

   @Nullable
   public static IntermediaryShaderModule begin(RenderPipeline pipeline) {
      abandon();
      if (!served) {
         return null;
      } else {
         String text = SHIPPED.get(pipeline);
         if (text == null) {
            text = SHIPPED_BY_NAME.get(pipeline.getLocation().toString());
         }

         if (text == null) {
            return null;
         } else {
            String key = pipeline.getLocation().toString();
            GeometryStage.InFlight previous = PENDING.remove(key);
            if (previous != null) {
               free(previous);
            }

            long compiler = Shaderc.shaderc_compiler_initialize();
            if (compiler == 0L) {
               Velorium.logger().error("Could not compile geometry stage for {}: shaderc initialize failed", pipeline.getLocation());
               return null;
            } else {
               long options = Shaderc.shaderc_compile_options_initialize();

               Object copy;
               try {
                  Shaderc.shaderc_compile_options_set_target_env(options, 0, 4202496);
                  Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
                  Shaderc.shaderc_compile_options_set_auto_map_locations(options, true);
                  ShaderDefines defines = pipeline.getShaderDefines();

                  for (Entry<String, String> macro : defines.values().entrySet()) {
                     Shaderc.shaderc_compile_options_add_macro_definition(options, macro.getKey(), macro.getValue());
                  }

                  for (String flag : defines.flags()) {
                     Shaderc.shaderc_compile_options_add_macro_definition(options, flag, "");
                  }

                  Shaderc.shaderc_compile_options_add_macro_definition(options, "gl_VertexID", "gl_VertexIndex");
                  Shaderc.shaderc_compile_options_add_macro_definition(options, "gl_InstanceID", "gl_InstanceIndex");
                  ByteBuffer source = MemoryUtil.memUTF8(text, false);
                  ByteBuffer name = MemoryUtil.memUTF8(pipeline.getLocation().toString() + "/gsh");
                  ByteBuffer entry = MemoryUtil.memUTF8("main");

                  try {
                     long result = Shaderc.shaderc_compile_into_spv(compiler, source, 3, name, entry, options);
                     if (result == 0L) {
                        Velorium.logger().error("Could not compile geometry stage for {}: shaderc gave no result", pipeline.getLocation());
                        return null;
                     }

                     try {
                        int status = Shaderc.shaderc_result_get_compilation_status(result);
                        if (status != 0) {
                           String error = Shaderc.shaderc_result_get_error_message(result);
                           Velorium.logger().error("Geometry shader compilation failed for {}: {}", pipeline.getLocation(), error);
                           return null;
                        }

                        ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
                        if (bytes != null) {
                           ByteBuffer copyx = MemoryUtil.memAlloc(bytes.remaining());
                           copyx.put(bytes);
                           copyx.flip();
                           String filename = pipeline.getLocation().toString().replace('/', '_').replace(':', '_') + "_gsh";
                           ByteBuffer patched = PackNames.patch(filename, RawLocals.patch(filename, copyx));
                           IntermediaryShaderModule module = module(filename, patched);
                           if (module == null) {
                              return null;
                           }
                           GeometryStage.InFlight flight = new GeometryStage.InFlight(pipeline, module);
                           BUILDING.set(flight);
                           PENDING.put(key, flight);
                           Velorium.logger().info("Compiled geometry shader stage for {}", key);
                           return module;
                        }

                        copy = null;
                     } finally {
                        Shaderc.shaderc_result_release(result);
                     }
                  } finally {
                     MemoryUtil.memFree(entry);
                     MemoryUtil.memFree(name);
                     MemoryUtil.memFree(source);
                  }
               } finally {
                  Shaderc.shaderc_compile_options_release(options);
                  Shaderc.shaderc_compiler_release(compiler);
               }

               return (IntermediaryShaderModule)copy;
            }
         }
      }
   }

   public static long createDeviceModule(VulkanDevice device, MemoryStack stack) {
      GeometryStage.InFlight flight = BUILDING.get();
      return flight != null && flight.module != null ? createDeviceModule(flight, device, stack) : 0L;
   }

   public static long createDeviceModule(String pipelineName, VulkanDevice device, MemoryStack stack) {
      GeometryStage.InFlight flight = PENDING.get(pipelineName);
      if (flight == null || flight.module == null) {
         flight = BUILDING.get();
      }

      return flight != null && flight.module != null ? createDeviceModule(flight, device, stack) : 0L;
   }

   private static long createDeviceModule(GeometryStage.InFlight flight, VulkanDevice device, MemoryStack stack) {
      if (flight.handle != 0L) {
         return flight.handle;
      } else {
         VkShaderModuleCreateInfo createInfo = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(flight.module.spirv());
         LongBuffer pShaderModule = stack.callocLong(1);
         int result = VK12.vkCreateShaderModule(device.vkDevice(), createInfo, null, pShaderModule);
         if (result != 0) {
            VulkanUtils.crashIfFailure(device, result, "Can't compile geometry shader for pipeline " + flight.pipeline.getLocation());
            return 0L;
         } else {
            flight.device = device;
            flight.handle = pShaderModule.get(0);
            return flight.handle;
         }
      }
   }

   public static void taken() {
      GeometryStage.InFlight flight = BUILDING.get();
      if (flight != null) {
         BUILDING.remove();
         PENDING.remove(flight.pipeline.getLocation().toString());
         free(flight);
      }
   }

   public static void taken(String pipelineName) {
      GeometryStage.InFlight flight = PENDING.remove(pipelineName);
      if (flight != null) {
         if (BUILDING.get() == flight) {
            BUILDING.remove();
         }

         free(flight);
      } else {
         taken();
      }
   }

   private static void abandon() {
      GeometryStage.InFlight flight = BUILDING.get();
      if (flight != null) {
         BUILDING.remove();
         PENDING.remove(flight.pipeline.getLocation().toString());
         free(flight);
      }
   }

   private static void free(GeometryStage.InFlight flight) {
      if (flight.handle != 0L && flight.device != null) {
         VK12.vkDestroyShaderModule(flight.device.vkDevice(), flight.handle, null);
         flight.handle = 0L;
      }

      if (flight.module != null) {
         flight.module.close();
         flight.module = null;
      }
   }

   private static GeometryFold.Result fold(RenderPipeline pipeline, String path, String geometry, String fragment) {
      long compiler = Shaderc.shaderc_compiler_initialize();
      if (compiler == 0L) {
         return GeometryFold.Result.refused("could not be read, shaderc giving no compiler");
      } else {
         long options = Shaderc.shaderc_compile_options_initialize();
         ShaderDefines defines = pipeline.getShaderDefines();

         for (Entry<String, String> macro : defines.values().entrySet()) {
            Shaderc.shaderc_compile_options_add_macro_definition(options, macro.getKey(), macro.getValue());
         }

         for (String flag : defines.flags()) {
            Shaderc.shaderc_compile_options_add_macro_definition(options, flag, "");
         }

         ByteBuffer source = MemoryUtil.memUTF8(geometry, false);
         ByteBuffer name = MemoryUtil.memUTF8(path);
         ByteBuffer entry = MemoryUtil.memUTF8("main");

         GeometryFold.Result var15;
         try {
            long result = Shaderc.shaderc_compile_into_preprocessed_text(compiler, source, 3, name, entry, options);
            if (result == 0L) {
               return GeometryFold.Result.refused("could not be read, shaderc giving no result");
            }

            try {
               ByteBuffer bytes = Shaderc.shaderc_result_get_bytes(result);
               if (Shaderc.shaderc_result_get_compilation_status(result) == 0 && bytes != null) {
                  return GeometryFold.fold(StandardCharsets.UTF_8.decode(bytes).toString(), fragment);
               }

               var15 = GeometryFold.Result.refused("did not preprocess: " + Shaderc.shaderc_result_get_error_message(result));
            } finally {
               Shaderc.shaderc_result_release(result);
            }
         } finally {
            MemoryUtil.memFree(entry);
            MemoryUtil.memFree(name);
            MemoryUtil.memFree(source);
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
         }

         return var15;
      }
   }

   public static void close() {
      SHIPPED.clear();
      SHIPPED_BY_NAME.clear();
      noted = false;

      for (GeometryStage.InFlight flight : PENDING.values()) {
         free(flight);
      }

      PENDING.clear();
      abandon();
   }

   private static final class InFlight {
      private final RenderPipeline pipeline;
      private IntermediaryShaderModule module;
      private VulkanDevice device;
      private long handle;

      private InFlight(RenderPipeline pipeline, IntermediaryShaderModule module) {
         this.pipeline = pipeline;
         this.module = module;
      }
   }

   // 26.2 form: the intermediary module is built from SPIR-V bytes by the
   // game's own factory, whose failure is a checked exception; the 26.3
   // frontend module constructor folded that into the module itself.
   @Nullable
   private static IntermediaryShaderModule module(String filename, ByteBuffer patched) {
      try {
         return IntermediaryShaderModule.createFromSpirv(filename, patched);
      } catch (ShaderCompileException failure) {
         Velorium.logger().error("Could not reflect geometry stage {}: {}", filename, failure.getMessage());
         return null;
      }
   }
}
