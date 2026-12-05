package dev.velorium.render;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.backend.api.SpvModule.Reflection;
import com.mojang.renderpearl.backend.api.SpvModule.Reflection.Descriptor;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import dev.velorium.cache.ModuleCache;
import dev.velorium.glsl.LoadClock;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

public final class ComputeShader {
   private ComputeShader() {
   }

   public static ComputeShader.@Nullable Compiled build(VulkanDevice vulkan, String label, String source, String stage, Function<String, ByteBuffer> compile) throws Exception {
      long began = System.nanoTime();
      RawLocals.begin();

      Object module;
      try {
         ByteBuffer spirv = compile.apply(source);
         ModuleCache.building(label);
         if (spirv != null) {
            SPIRVModule modulex = new SPIRVModule(RawLocals.patch(label, spirv), ShaderType.VERTEX);

            ComputeShader.Compiled var9;
            try {
               var9 = compile(vulkan, modulex);
            } catch (Throwable var16) {
               try {
                  modulex.close();
               } catch (Throwable var15) {
                  var16.addSuppressed(var15);
               }

               throw var16;
            }

            modulex.close();
            return var9;
         }

         module = null;
      } finally {
         RawLocals.end();
         LoadClock.module(System.nanoTime() - began);
      }

      return (ComputeShader.Compiled)module;
   }

   private static ComputeShader.Compiled compile(VulkanDevice vulkan, SpvModule module) throws Exception {
      Reflection reflection = module.reflect();
      List<ComputeShader.Binding> bindings = new ArrayList<>();
      int binding = 0;

      for (int type : new int[]{1, 2, 6, 7}) {
         boolean buffer = type == 1 || type == 2;

         for (Descriptor descriptor : reflection.descriptors(type)) {
            descriptor.descriptorSetIndex(0);
            descriptor.binding(binding++);
            bindings.add(new ComputeShader.Binding(buffer, descriptor.name()));
         }
      }

      for (int type : new int[]{10, 11}) {
         if (!reflection.descriptors(type).isEmpty()) {
            throw new IllegalStateException(
               "a separate image or sampler, which the engine binds on no road, is declared by " + ((Descriptor)reflection.descriptors(type).getFirst()).name()
            );
         }
      }

      MemoryStack stack = MemoryStack.stackPush();

      ComputeShader.Compiled var22;
      try {
         VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(module.spv());
         LongBuffer handle = stack.callocLong(1);
         int result = VK12.vkCreateShaderModule(vulkan.vkDevice(), info, null, handle);
         if (result != 0) {
            throw new IllegalStateException("vkCreateShaderModule answered " + result);
         }

         var22 = new ComputeShader.Compiled(handle.get(0), List.copyOf(bindings));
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

      return var22;
   }

   public record Binding(boolean buffer, String name) {
   }

   public record Compiled(long module, List<ComputeShader.Binding> entries) {
   }
}
