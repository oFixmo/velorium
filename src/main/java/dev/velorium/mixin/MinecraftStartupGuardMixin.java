package dev.velorium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.velorium.render.StartupGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({Minecraft.class})
public abstract class MinecraftStartupGuardMixin {
   @WrapOperation(
      method = {"<init>"},
      at = {@At(
         value = "FIELD",
         target = "Lnet/minecraft/client/Options;startedCleanly:Z",
         opcode = 180
      )},
      require = 1
   )
   private boolean velorium$keepTheChosenBackend(Options options, Operation<Boolean> original) {
      return StartupGuard.startedCleanly(options, (Boolean)original.call(new Object[]{options}));
   }
}
