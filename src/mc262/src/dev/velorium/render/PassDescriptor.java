package dev.velorium.render;

import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderPass.RenderArea;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import org.joml.Vector4fc;

// 26.2 form: the descriptor is its own mutable builder here, so this wraps
// one directly instead of a separate Builder type.
public final class PassDescriptor {
   private final RenderPassDescriptor descriptor;

   private PassDescriptor(Supplier<String> label) {
      this.descriptor = RenderPassDescriptor.create(label);
   }

   public static PassDescriptor create(Supplier<String> label) {
      return new PassDescriptor(label);
   }

   public PassDescriptor withColorAttachment(GpuTextureView view) {
      this.descriptor.withColorAttachment(view);
      return this;
   }

   public PassDescriptor withColorAttachment(GpuTextureView view, Optional<Vector4fc> clear) {
      this.descriptor.withColorAttachment(view, clear);
      return this;
   }

   public PassDescriptor withUnusedColorAttachment() {
      this.descriptor.withUnusedColorAttachment();
      return this;
   }

   public PassDescriptor withDepthAttachment(GpuTextureView view) {
      this.descriptor.withDepthAttachment(view);
      return this;
   }

   public PassDescriptor withDepthAttachment(GpuTextureView view, OptionalDouble clear) {
      this.descriptor.withDepthAttachment(view, clear);
      return this;
   }

   public PassDescriptor withRenderArea(RenderArea area) {
      this.descriptor.withRenderArea(area);
      return this;
   }

   public RenderPassDescriptor build() {
      return this.descriptor;
   }
}
