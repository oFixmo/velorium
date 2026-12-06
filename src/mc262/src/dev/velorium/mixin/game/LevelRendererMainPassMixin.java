package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.velorium.render.LevelPass;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({ChunkSectionsToRender.class})
public abstract class LevelRendererMainPassMixin {
   // 26.2: LevelRenderer creates no main pass; each section group creates
   // its own pass inside renderGroup, which becomes the LevelPass for the
   // group's duration. With Sodium present renderGroup is cancelled before
   // this call and the Sodium-side path holds the pass instead.
   @WrapOperation(
      method = {"renderGroup"},
      require = 1,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"
      )}
   )
   private RenderPass velorium$levelPass(
      CommandEncoder encoder,
      Supplier<String> label,
      GpuTextureView colour,
      Optional<?> clearColour,
      GpuTextureView depth,
      OptionalDouble clearDepth,
      Operation<RenderPass> original
   ) {
      RenderPass first = (RenderPass)original.call(new Object[]{encoder, label, colour, clearColour, depth, clearDepth});
      return LevelPass.open(
         first, colour, depth, () -> (RenderPass)original.call(new Object[]{encoder, label, colour, Optional.empty(), depth, OptionalDouble.empty()})
      );
   }
}
