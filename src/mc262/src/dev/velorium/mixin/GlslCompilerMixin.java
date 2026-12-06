package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.vulkan.glsl.GlslCompiler;
import com.mojang.blaze3d.vulkan.glsl.IntermediaryShaderModule;
import com.mojang.blaze3d.vulkan.glsl.ShaderCompileException;
import dev.velorium.cache.ModuleCache;
import dev.velorium.glsl.LoadClock;
import dev.velorium.render.PackNames;
import dev.velorium.render.RawLocals;
import dev.velorium.render.SamplerReach;
import dev.velorium.render.ShaderDebugInfo;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;

// 26.2 form: the compiler's options are fixed in its constructor (debug
// info always on, auto-map-locations already on, the gl_VertexID macros
// already global defines), so the 26.3 legacy-options wrap has nothing to
// do here. What remains: suppress the debug info unless asked, patch and
// narrow the SPIR-V at the one construction seat (createFromSpirv, called
// from createIntermediary), serve the module cache around
// createIntermediary, and allow the line/volume sampler dimensions the
// bind-group builder would otherwise refuse (the VOL-1 seat on this line).
@Mixin({GlslCompiler.class})
public abstract class GlslCompilerMixin {
   @WrapOperation(
      method = {"<init>"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lorg/lwjgl/util/shaderc/Shaderc;shaderc_compile_options_set_generate_debug_info(J)V"
      )}
   )
   private void velorium$skipDebugInfo(long options, Operation<Void> original) {
      ShaderDebugInfo.announce();
      if (ShaderDebugInfo.asked()) {
         original.call(new Object[]{options});
      }
   }

   @WrapOperation(
      method = {"createIntermediary"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/vulkan/glsl/IntermediaryShaderModule;createFromSpirv(Ljava/lang/String;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vulkan/glsl/IntermediaryShaderModule;"
      )}
   )
   private IntermediaryShaderModule velorium$zeroLocals(String filename, ByteBuffer spirv, Operation<IntermediaryShaderModule> original) {
      ByteBuffer patched = PackNames.patch(filename, RawLocals.patch(filename, spirv));
      IntermediaryShaderModule module = (IntermediaryShaderModule)original.call(new Object[]{filename, patched});
      return SamplerReach.narrow(filename, module);
   }

   @WrapOperation(
      method = {"addToBindGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/vulkan/glsl/SpvSampler;dimensions()I"
      )}
   )
   private static int velorium$allowLineAndVolume(@Coerce Object sampler, Operation<Integer> original) {
      int dimensions = (Integer)original.call(new Object[]{sampler});
      return dimensions != 0 && dimensions != 2 ? dimensions : 1;
   }

   @WrapMethod(
      method = {"createIntermediary"},
      require = 1
   )
   private IntermediaryShaderModule velorium$module(String filename, String source, ShaderType type, Operation<IntermediaryShaderModule> original) throws ShaderCompileException {
      long began = System.nanoTime();
      RawLocals.begin();

      IntermediaryShaderModule var13;
      try {
         // The defines are already injected into the source text on this
         // line (GlslPreprocessor runs inside createIntermediary and in
         // VulkanDevice.compileShader), so source + type is the whole key.
         String key = ModuleCache.keyOf(source, type.name(), "");
         ByteBuffer served = ModuleCache.lookup(key);
         if (served == null) {
            ModuleCache.building(filename);
            IntermediaryShaderModule built = (IntermediaryShaderModule)original.call(new Object[]{filename, source, type});
            ModuleCache.store(key, built.spirv());
            return built;
         }

         IntermediaryShaderModule module = IntermediaryShaderModule.createFromSpirv(filename, served);
         var13 = SamplerReach.narrow(filename, module);
      } finally {
         RawLocals.end();
         LoadClock.module(System.nanoTime() - began);
      }

      return var13;
   }
}
