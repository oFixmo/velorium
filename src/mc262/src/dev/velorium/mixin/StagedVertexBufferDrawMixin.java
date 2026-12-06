package dev.velorium.mixin;

import dev.velorium.render.BlockEntityMark;
import net.minecraft.client.renderer.StagedVertexBuffer.Draw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin({Draw.class})
public abstract class StagedVertexBufferDrawMixin implements BlockEntityMark {
   @Unique
   private boolean velorium$blockEntity;

   @Override
   public boolean velorium$fromBlockEntity() {
      return this.velorium$blockEntity;
   }

   @Override
   public void velorium$fromBlockEntity(boolean fromBlockEntity) {
      this.velorium$blockEntity = fromBlockEntity;
   }
}
