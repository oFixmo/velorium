package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.api.SpvModule.Reflection.Descriptor;
import com.mojang.renderpearl.frontend.shaders.SPIRVModule;
import dev.velorium.render.SamplerReach;
import java.nio.IntBuffer;
import java.util.List;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({SPIRVModule.class})
public abstract class SPIRVModuleMixin implements SamplerReach.Narrowable {
   @Unique
   private Set<String> velorium$unreached = Set.of();

   @Override
   public void velorium$unreached(Set<String> unreached) {
      this.velorium$unreached = unreached;
   }

   @WrapOperation(
      method = {"doReflection"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/frontend/shaders/SPIRVModule;generateDescriptorList(JJLjava/nio/IntBuffer;I)Ljava/util/List;"
      )}
   )
   private List<Descriptor> velorium$reached(long compiler, long resources, IntBuffer spirv, int type, Operation<List<Descriptor>> original) {
      return SamplerReach.keep((List<Descriptor>)original.call(new Object[]{compiler, resources, spirv, type}), type, this.velorium$unreached);
   }
}
