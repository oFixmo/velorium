package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.frontend.shaders.GlslCompiler;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import dev.velorium.cache.ModuleCache;
import dev.velorium.glsl.LoadClock;
import dev.velorium.render.PackNames;
import dev.velorium.render.RawLocals;
import dev.velorium.render.SamplerReach;
import dev.velorium.render.ShaderDebugInfo;
import java.nio.ByteBuffer;
import java.util.Map.Entry;
import net.minecraft.client.renderer.ShaderDefines;
import org.lwjgl.util.shaderc.Shaderc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({GlslCompiler.class})
public abstract class GlslCompilerMixin {
   @WrapOperation(
      method = {"createBaseShaderOptions"},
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
      method = {"compileToSpv"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/frontend/shaders/GlslCompiler;createBaseShaderOptions()J"
      )}
   )
   private long velorium$legacyOptions(GlslCompiler compiler, Operation<Long> original, @Local(argsOnly = true,ordinal = 0) String name) {
      long options = (Long)original.call(new Object[]{compiler});
      if (RawLocals.ours(debugName(name))) {
         Shaderc.shaderc_compile_options_set_auto_map_locations(options, true);
         Shaderc.shaderc_compile_options_add_macro_definition(options, "gl_VertexID", "gl_VertexIndex");
         Shaderc.shaderc_compile_options_add_macro_definition(options, "gl_InstanceID", "gl_InstanceIndex");
      }

      return options;
   }

   @WrapOperation(
      method = {"compileToSpv"},
      require = 1,
      at = {@At(
         value = "NEW",
         target = "com/mojang/renderpearl/frontend/shaders/SPIRVModule"
      )}
   )
   private SPIRVModule velorium$zeroLocals(ByteBuffer spirv, ShaderType type, Operation<SPIRVModule> original, @Local(argsOnly = true,ordinal = 0) String name) {
      String filename = debugName(name);
      ByteBuffer patched = PackNames.patch(filename, RawLocals.patch(filename, spirv));
      SPIRVModule module = (SPIRVModule)original.call(new Object[]{patched, type});
      SamplerReach.narrow(filename, patched, module);
      return module;
   }

   @WrapMethod(
      method = {"compileToSpv"},
      require = 1
   )
   private SpvModule velorium$module(
      String name, String source, ShaderType type, ShaderDefines defines, ShaderSource shaderSource, Operation<SpvModule> original
   ) {
      long began = System.nanoTime();
      RawLocals.begin();

      SPIRVModule var13;
      try {
         String filename = debugName(name);
         String key = ModuleCache.keyOf(source, type.name(), velorium$defines(defines));
         ByteBuffer served = ModuleCache.lookup(key);
         if (served == null) {
            ModuleCache.building(filename);
            SpvModule built = (SpvModule)original.call(new Object[]{name, source, type, defines, shaderSource});
            ModuleCache.store(key, built.spv());
            return built;
         }

         SPIRVModule module = new SPIRVModule(served, type);
         SamplerReach.narrow(filename, served, module);
         var13 = module;
      } finally {
         RawLocals.end();
         LoadClock.module(System.nanoTime() - began);
      }

      return var13;
   }

   @Unique
   private static String velorium$defines(ShaderDefines defines) {
      StringBuilder described = new StringBuilder();
      defines.values()
         .entrySet()
         .stream()
         .sorted(Entry.comparingByKey())
         .forEach(define -> described.append((String)define.getKey()).append('=').append((String)define.getValue()).append('\n'));
      defines.flags().stream().sorted().forEach(flag -> described.append(flag).append('\n'));
      return described.toString();
   }

   @Unique
   private static String debugName(String name) {
      return name.replace('/', '_').replace(':', '_');
   }
}
