package dev.velorium.mixin.access;

import com.mojang.blaze3d.systems.GpuDeviceBackend;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import com.mojang.blaze3d.systems.RenderPassBackend;
import java.util.List;
import java.util.Optional;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.jspecify.annotations.Nullable;

// 26.2 only: LevelPass extends the concrete pass class, so it needs the
// delegate's own innards to initialise its (inert) superclass state.
@Mixin({RenderPass.class})
public interface RenderPassAccessor {
   @Accessor("backend")
   RenderPassBackend velorium$backend();

   @Accessor("device")
   GpuDeviceBackend velorium$device();

   @Accessor("colorAttachments")
   List<RenderPassDescriptor.Attachment<Optional<Vector4fc>>> velorium$colorAttachments();

   @Accessor("onFinish")
   Runnable velorium$onFinish();

   @Accessor("renderArea")
   RenderPass.RenderArea velorium$renderArea();
}
